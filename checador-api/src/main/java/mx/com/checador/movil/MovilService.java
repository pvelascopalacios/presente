package mx.com.checador.movil;

import lombok.RequiredArgsConstructor;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.common.Hashes;
import mx.com.checador.domain.dispositivo.Dispositivo;
import mx.com.checador.domain.dispositivo.DispositivoRepository;
import mx.com.checador.domain.empleado.Empleado;
import mx.com.checador.domain.empleado.EmpleadoRepository;
import mx.com.checador.movil.dto.CodigoMovilDto;
import mx.com.checador.movil.dto.MovilDto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Optional;

/**
 * Checada móvil: el celular personal es un registro de dispositivo ligado al empleado
 * (empleado_id no nulo). Hay uno por empleado; al generar un código nuevo se reutiliza
 * y el celular anterior deja de servir.
 */
@Service
@Transactional
@RequiredArgsConstructor
public class MovilService {

    private final JdbcTemplate jdbcTemplate;
    private final EmpleadoRepository empleadoRepository;
    private final DispositivoRepository dispositivoRepository;
    private final BitacoraService bitacora;

    @Value("${checador.kiosco.vinculacion-minutos:30}")
    private int vinculacionMinutos;

    @Transactional(readOnly = true)
    public MovilDto obtener(Long empleadoId) {
        Empleado e = empleado(empleadoId);
        return dto(e.getEmpleadoId(), permitido(empleadoId), dispositivoRepository.personalDe(empleadoId));
    }

    public MovilDto permiso(Long empleadoId, boolean permitido) {
        Empleado e = empleado(empleadoId);
        boolean antes = permitido(empleadoId);
        if (permitido && !Boolean.TRUE.equals(e.getActivo())) {
            throw BusinessException.unprocessable("El empleado está dado de baja.");
        }
        jdbcTemplate.update("UPDATE empleado SET checa_movil = ? WHERE empleado_id = ?", permitido, empleadoId);
        Optional<Dispositivo> d = dispositivoRepository.personalDe(empleadoId);
        if (!permitido && d.isPresent()) {
            limpiar(d.get());
            d.get().setActivo(false);
            dispositivoRepository.saveAndFlush(d.get());
        }
        bitacora.registrar(permitido ? "MOVIL_PERMITIDO" : "MOVIL_RETIRADO", "empleado", empleadoId,
                Map.of("permitido", antes), Map.of("permitido", permitido));
        return dto(empleadoId, permitido, dispositivoRepository.personalDe(empleadoId));
    }

    public CodigoMovilDto nuevoCodigo(Long empleadoId) {
        Empleado e = empleado(empleadoId);
        if (!Boolean.TRUE.equals(e.getActivo())) {
            throw BusinessException.unprocessable("El empleado está dado de baja.");
        }
        if (!permitido(empleadoId)) {
            throw BusinessException.unprocessable("Primero activa la checada móvil para este empleado.");
        }
        Dispositivo d = dispositivoRepository.personalDe(empleadoId).orElseGet(() -> {
            Dispositivo n = new Dispositivo();
            n.setEmpresaId(e.getEmpresaId());
            n.setEmpleadoId(empleadoId);
            n.setCodigo("CEL-" + empleadoId);
            n.setTipo("PERSONAL");
            n.setPropiedad("PROPIO"); // el celular es del empleado: nunca se cobra
            return n;
        });
        boolean estabaVinculado = d.getTokenHash() != null;
        d.setSucursalId(e.getSucursalId());
        d.setActivo(true);
        limpiar(d);
        String codigo = Hashes.codigoVinculacion();
        d.setCodigoVinculacionHash(Hashes.sha256Hex(Hashes.normalizarCodigo(codigo)));
        d.setCodigoVinculacionExpira(Instant.now().plus(vinculacionMinutos, ChronoUnit.MINUTES));
        d = dispositivoRepository.saveAndFlush(d);
        bitacora.registrar("MOVIL_CODIGO", "empleado", empleadoId,
                Map.of("vinculado", estabaVinculado), Map.of("dispositivo", d.getDispositivoId()));
        return new CodigoMovilDto(dto(empleadoId, true, Optional.of(d)), codigo, d.getCodigoVinculacionExpira());
    }

    public MovilDto desvincular(Long empleadoId) {
        empleado(empleadoId);
        Dispositivo d = dispositivoRepository.personalDe(empleadoId)
                .orElseThrow(() -> BusinessException.notFound("El empleado no tiene un celular vinculado."));
        limpiar(d);
        d.setCodigoVinculacionHash(null);
        d.setCodigoVinculacionExpira(null);
        d = dispositivoRepository.saveAndFlush(d);
        bitacora.registrar("MOVIL_DESVINCULADO", "empleado", empleadoId, Map.of("dispositivo", d.getDispositivoId()), null);
        return dto(empleadoId, permitido(empleadoId), Optional.of(d));
    }

    // ------------------------------------------------------------------

    /** El token del celular anterior deja de servir. */
    private static void limpiar(Dispositivo d) {
        d.setTokenHash(null);
        d.setVinculadoEn(null);
        d.setNombre(null);
        d.setPendientesCola(null);
    }

    private Empleado empleado(Long id) {
        return empleadoRepository.findById(id).orElseThrow(() -> BusinessException.notFound("El empleado no existe."));
    }

    private boolean permitido(Long empleadoId) {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "SELECT checa_movil FROM empleado WHERE empleado_id = ?", Boolean.class, empleadoId));
    }

    private MovilDto dto(Long empleadoId, boolean permitido, Optional<Dispositivo> od) {
        Dispositivo d = od.filter(x -> Boolean.TRUE.equals(x.getActivo())).orElse(null);
        Instant ultima = null;
        if (d != null) {
            Timestamp t = jdbcTemplate.queryForObject(
                    "SELECT max(ts_checada) FROM checada WHERE empleado_id = ? AND dispositivo_id = ?",
                    Timestamp.class, empleadoId, d.getDispositivoId());
            ultima = t == null ? null : t.toInstant();
        }
        boolean vinculado = d != null && d.getTokenHash() != null;
        Instant expira = d != null && d.getCodigoVinculacionExpira() != null
                && d.getCodigoVinculacionExpira().isAfter(Instant.now()) ? d.getCodigoVinculacionExpira() : null;
        return new MovilDto(permitido, vinculado,
                vinculado ? d.getNombre() : null,
                vinculado ? d.getVinculadoEn() : null,
                vinculado ? d.getUltimaConexion() : null,
                vinculado ? d.getVersionApp() : null,
                vinculado ? d.getPendientesCola() : null,
                expira, ultima);
    }
}
