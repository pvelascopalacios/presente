package mx.com.checador.contador;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mx.com.checador.auth.AuthService;
import mx.com.checador.auth.dto.SesionDto;
import mx.com.checador.common.BusinessException;
import mx.com.checador.contador.dto.ContadorDto;
import mx.com.checador.contador.dto.ContadorEmpresaDto;
import mx.com.checador.reporte.ReporteService;
import mx.com.checador.tenant.TenantSession;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Lo que hace el contador fuera de una empresa: ver sus clientes, entrar a uno y descargar de varios a la vez. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ContadorService {

    /** Reportes que se pueden descargar en lote. */
    public static final Set<String> TIPOS = Set.of("checadas", "asistencia", "concentrado", "horas-extra");

    private final JdbcTemplate jdbc;
    private final ContadorAuthService auth;
    private final ContadorAccesos accesos;
    private final TenantSession tenantSession;
    private final AuthService authService;
    private final ReporteService reportes;

    @Transactional(readOnly = true)
    public List<ContadorEmpresaDto> empresas(Long contadorId) {
        auth.yo(contadorId);
        return jdbc.query("SELECT * FROM contador_empresas(?)", (rs, i) -> {
            Timestamp ultima = rs.getTimestamp("ultima_checada");
            return new ContadorEmpresaDto(rs.getLong("empresa_id"), rs.getString("clave"), rs.getString("nombre"),
                    rs.getBoolean("activo"), rs.getLong("empleados"), rs.getLong("sucursales"), rs.getLong("checadas_hoy"),
                    rs.getLong("por_revisar"), rs.getLong("rechazadas"), ultima == null ? null : ultima.toInstant());
        }, contadorId);
    }

    /** Sesión normal del panel dentro de la empresa, con el usuario del contador en ella. */
    @Transactional
    public SesionDto entrarEmpresa(Long contadorId, Long empresaId, InetAddress ip, String userAgent) {
        ContadorDto c = auth.yo(contadorId);
        if (c.debeCambiarPassword()) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "Cambia tu contraseña temporal antes de entrar a una empresa.");
        }
        validarAcceso(contadorId, empresaId);
        long usuarioId = accesos.asegurarUsuario(contadorId, c.nombre(), empresaId);
        return authService.sesionDeUsuario(usuarioId, ip, userAgent);
    }

    /**
     * Descarga en lote: un .zip con una carpeta por empresa y un archivo por reporte.
     * Las empresas pausadas se saltan y se explican en LEEME.txt.
     */
    @Transactional(readOnly = true)
    public byte[] exportar(Long contadorId, LocalDate desde, LocalDate hasta, Collection<String> tipos,
                           Collection<Long> empresaIds) {
        ContadorDto c = auth.yo(contadorId);
        if (c.debeCambiarPassword()) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "Cambia tu contraseña temporal antes de descargar.");
        }
        if (tipos == null || tipos.isEmpty() || !TIPOS.containsAll(tipos)) {
            throw BusinessException.badRequest("Elige qué descargar: checadas, asistencia, concentrado u horas-extra.");
        }
        // El rango se valida antes: un error dentro de un reporte marcaría la transacción para rollback.
        if (desde == null || hasta == null || hasta.isBefore(desde)) {
            throw BusinessException.badRequest("La fecha final no puede ser anterior a la inicial.");
        }
        if (java.time.temporal.ChronoUnit.DAYS.between(desde, hasta) >= 93) {
            throw BusinessException.badRequest("El rango máximo de la descarga es de 93 días.");
        }
        Map<Long, ContadorEmpresaDto> mias = new LinkedHashMap<>();
        empresas(contadorId).forEach(e -> mias.put(e.empresaId(), e));
        List<Long> ids = (empresaIds == null || empresaIds.isEmpty()) ? new ArrayList<>(mias.keySet()) : new ArrayList<>(empresaIds);
        if (ids.isEmpty()) {
            throw BusinessException.unprocessable("No tienes empresas asignadas.");
        }

        List<String> avisos = new ArrayList<>();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
            for (Long id : ids) {
                ContadorEmpresaDto e = mias.get(id);
                if (e == null) {
                    throw new BusinessException(HttpStatus.FORBIDDEN, "No tienes acceso a una de las empresas elegidas.");
                }
                if (!e.activo()) {
                    avisos.add(e.nombre() + ": el panel de la empresa está pausado; no se descargó.");
                    continue;
                }
                tenantSession.fijar(id);
                for (String tipo : tipos.stream().sorted().toList()) {
                    ReporteService.Archivo a = switch (tipo) {
                        case "checadas" -> reportes.checadas(desde, hasta);
                        case "asistencia" -> reportes.asistencia(desde, hasta);
                        case "concentrado" -> reportes.concentradoNomina(desde, hasta);
                        default -> reportes.horasExtra(desde, hasta);
                    };
                    zip.putNextEntry(new ZipEntry(e.clave() + "/" + a.nombre()));
                    zip.write(a.contenido());
                    zip.closeEntry();
                }
            }
            if (!avisos.isEmpty()) {
                zip.putNextEntry(new ZipEntry("LEEME.txt"));
                zip.write(("Algunas empresas no se descargaron:\r\n\r\n" + String.join("\r\n", avisos) + "\r\n")
                        .getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        } catch (IOException ex) {
            throw new IllegalStateException("No se pudo armar el .zip", ex);
        }
        log.info("Contador {} descargó {} de {} empresa(s), {} a {}", contadorId, tipos, ids.size(), desde, hasta);
        return out.toByteArray();
    }

    private void validarAcceso(Long contadorId, Long empresaId) {
        List<Boolean> activo = jdbc.queryForList("SELECT activo FROM contador_empresas(?) WHERE empresa_id = ?",
                Boolean.class, contadorId, empresaId);
        if (activo.isEmpty()) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "No tienes acceso a esa empresa.");
        }
        if (!Boolean.TRUE.equals(activo.get(0))) {
            throw new BusinessException(HttpStatus.FORBIDDEN,
                    "El panel de esa empresa está pausado. Avísale a tu cliente para que lo reactive.");
        }
    }
}
