package mx.com.checador.catalogo;

import lombok.RequiredArgsConstructor;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.catalogo.dto.CuentaEmpresaDto;
import mx.com.checador.catalogo.dto.EmpresaDto;
import mx.com.checador.catalogo.dto.EmpresaRequest;
import mx.com.checador.common.BusinessException;
import mx.com.checador.consola.PlanesProperties;
import mx.com.checador.domain.organizacion.Empresa;
import mx.com.checador.domain.organizacion.EmpresaRepository;
import mx.com.checador.jornada.JornadaService;
import mx.com.checador.security.CurrentUserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static mx.com.checador.catalogo.SucursalService.blancoANull;

/** Datos de la empresa de la sesión. */
@Service
@RequiredArgsConstructor
public class EmpresaService {

    private final EmpresaRepository repository;
    private final CurrentUserService currentUser;
    private final BitacoraService bitacora;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final PlanesProperties planes;
    private final JornadaService jornadas;

    /** Días hacia atrás que se recalculan al cambiar el inicio de operación (cabe en un recálculo de 93 días). */
    private static final int DIAS_RECALCULO = 92;

    /** Fila de empresa_suscripcion que ve la empresa. */
    private record Suscripcion(String plan, LocalDate pruebaHasta, LocalDate proximoCobro) {
    }

    @Transactional(readOnly = true)
    public EmpresaDto actual() {
        return dto(cargar());
    }

    @Transactional
    public EmpresaDto actualizar(EmpresaRequest req) {
        Empresa e = cargar();
        Map<String, Object> antes = resumen(e);

        String zona = req.zonaHoraria().trim();
        try {
            ZoneId.of(zona);
        } catch (DateTimeException ex) {
            throw BusinessException.badRequest("La zona horaria no es válida (ej.: America/Mexico_City).");
        }
        e.setRazonSocial(req.razonSocial().trim());
        e.setNombreComercial(blancoANull(req.nombreComercial()));
        String rfc = blancoANull(req.rfc());
        e.setRfc(rfc == null ? null : rfc.toUpperCase());
        e.setZonaHoraria(zona);
        e.setAvisoPrivacidadUrl(blancoANull(req.avisoPrivacidadUrl()));
        repository.saveAndFlush(e);
        // La razón social principal es la de la empresa: se mantienen iguales.
        jdbc.update("UPDATE razon_social SET nombre = ?, rfc = ? WHERE empresa_id = ? AND principal",
                e.getRazonSocial(), e.getRfc(), e.getEmpresaId());

        bitacora.registrar("EMPRESA_CAMBIO", "empresa", e.getEmpresaId(), antes, resumen(e));
        return dto(e);
    }

    /** Plan, prueba gratis e inicio de operación de la empresa de la sesión. */
    @Transactional(readOnly = true)
    public CuentaEmpresaDto cuenta() {
        return cuenta(cargar());
    }

    /**
     * Cambia desde cuándo se calculan jornadas y recalcula los días afectados (hasta 92 días atrás):
     * los días antes de la fecha dejan de tener jornada; los que entran se calculan. Las checadas no se tocan.
     */
    @Transactional
    public CuentaEmpresaDto cambiarInicioOperacion(LocalDate nueva) {
        Empresa e = cargar();
        LocalDate hoy = LocalDate.now(zona(e.getZonaHoraria()));
        if (nueva != null && (nueva.isBefore(hoy.minusYears(1)) || nueva.isAfter(hoy.plusMonths(6)))) {
            throw BusinessException.badRequest("Elige una fecha entre hace un año y dentro de seis meses.");
        }
        LocalDate antes = e.getInicioOperacion();
        if (Objects.equals(antes, nueva)) {
            return cuenta(e);
        }
        e.setInicioOperacion(nueva);
        repository.saveAndFlush(e);

        Map<String, Object> a = new LinkedHashMap<>();
        a.put("inicioOperacion", antes == null ? null : antes.toString());
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("inicioOperacion", nueva == null ? null : nueva.toString());
        bitacora.registrar("EMPRESA_INICIO_OPERACION", "empresa", e.getEmpresaId(), a, d);

        // Del día más antiguo de los dos a hoy, sin pasar de 92 días atrás.
        LocalDate limite = hoy.minusDays(DIAS_RECALCULO);
        LocalDate desde = antes == null || nueva == null ? limite : (antes.isBefore(nueva) ? antes : nueva);
        if (desde.isBefore(limite)) {
            desde = limite;
        }
        jornadas.recalcularRango(desde, hoy, null);
        return cuenta(e);
    }

    private CuentaEmpresaDto cuenta(Empresa e) {
        List<Suscripcion> filas = jdbc.query(
                "SELECT plan, prueba_hasta, proximo_cobro FROM empresa_suscripcion WHERE empresa_id = ?",
                (rs, i) -> new Suscripcion(rs.getString("plan"), rs.getObject("prueba_hasta", LocalDate.class),
                        rs.getObject("proximo_cobro", LocalDate.class)),
                e.getEmpresaId());
        Suscripcion s = filas.isEmpty() ? new Suscripcion(null, null, null) : filas.get(0);
        Long empleados = jdbc.queryForObject("SELECT count(*) FROM empleado WHERE empresa_id = ? AND activo",
                Long.class, e.getEmpresaId());
        BigDecimal mensualidad = s.plan() == null ? null : planes.mensualidad(s.plan(), empleados == null ? 0 : empleados);
        return new CuentaEmpresaDto(s.plan(), mensualidad, s.pruebaHasta(), s.proximoCobro(), e.getInicioOperacion());
    }

    private static ZoneId zona(String z) {
        try {
            return ZoneId.of(z == null ? "America/Mexico_City" : z);
        } catch (DateTimeException ex) {
            return ZoneId.of("America/Mexico_City");
        }
    }

    private Empresa cargar() {
        return repository.findById(currentUser.requerido().empresaId())
                .orElseThrow(() -> BusinessException.notFound("La empresa no existe."));
    }

    private static EmpresaDto dto(Empresa e) {
        return new EmpresaDto(e.getEmpresaId(), e.getClave(), e.getRazonSocial(), e.getNombreComercial(), e.getRfc(),
                e.getZonaHoraria(), e.getAvisoPrivacidadUrl(), e.getActualizadoEn());
    }

    private static Map<String, Object> resumen(Empresa e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("razonSocial", e.getRazonSocial());
        m.put("nombreComercial", e.getNombreComercial());
        m.put("rfc", e.getRfc());
        m.put("zonaHoraria", e.getZonaHoraria());
        m.put("avisoPrivacidadUrl", e.getAvisoPrivacidadUrl());
        return m;
    }
}
