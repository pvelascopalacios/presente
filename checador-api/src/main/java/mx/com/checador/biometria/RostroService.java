package mx.com.checador.biometria;

import lombok.RequiredArgsConstructor;
import mx.com.checador.biometria.dto.CodigoEnrolamientoDto;
import mx.com.checador.biometria.dto.RostroEstadoDto;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.common.Hashes;
import mx.com.checador.domain.acuerdo.EmpleadoAcuerdoRepository;
import mx.com.checador.domain.empleado.Empleado;
import mx.com.checador.domain.empleado.EmpleadoRepository;
import mx.com.checador.domain.empleado.MetodoChecada;
import mx.com.checador.domain.rostro.EmpleadoRostro;
import mx.com.checador.domain.rostro.EmpleadoRostroRepository;
import mx.com.checador.domain.rostro.EnrolamientoCodigo;
import mx.com.checador.domain.rostro.EnrolamientoCodigoRepository;
import mx.com.checador.security.CurrentUserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

/** Lado del panel: códigos de enrolamiento, estado y borrado de plantillas. */
@Service
@Transactional
@RequiredArgsConstructor
public class RostroService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final EmpleadoRepository empleadoRepository;
    private final EmpleadoAcuerdoRepository firmaRepository;
    private final EmpleadoRostroRepository rostroRepository;
    private final EnrolamientoCodigoRepository codigoRepository;
    private final BiometriaProperties props;
    private final CurrentUserService currentUser;
    private final BitacoraService bitacora;

    public CodigoEnrolamientoDto generarCodigo(Long empleadoId) {
        Empleado e = empleado(empleadoId);
        if (!Boolean.TRUE.equals(e.getActivo())) {
            throw BusinessException.unprocessable("El empleado está dado de baja.");
        }
        if (!tieneConsentimiento(empleadoId)) {
            throw BusinessException.unprocessable(
                    "El empleado no ha dado su consentimiento biométrico. Primero debe firmar el acuerdo eligiendo rostro.");
        }
        Instant ahora = Instant.now();
        codigoRepository.invalidarAnteriores(empleadoId, ahora);

        String codigo;
        do {
            codigo = String.format("%06d", RANDOM.nextInt(1_000_000));
        } while (codigoRepository.vigente(Hashes.sha256Hex(codigo), ahora).isPresent());

        EnrolamientoCodigo c = new EnrolamientoCodigo();
        c.setEmpresaId(e.getEmpresaId());
        c.setEmpleadoId(empleadoId);
        c.setCodigoHash(Hashes.sha256Hex(codigo));
        c.setExpiraEn(ahora.plus(props.enrolamientoMinutos(), ChronoUnit.MINUTES));
        c.setCreadoPor(currentUser.requerido().usuarioId());
        codigoRepository.saveAndFlush(c);
        bitacora.registrar("CODIGO_ENROLAMIENTO", "empleado", empleadoId, null, Map.of("expira", c.getExpiraEn().toString()));
        return new CodigoEnrolamientoDto(empleadoId, e.getNombreCompleto(), codigo, c.getExpiraEn());
    }

    @Transactional(readOnly = true)
    public RostroEstadoDto estado(Long empleadoId) {
        Empleado e = empleado(empleadoId);
        List<EmpleadoRostro> rs = rostroRepository.deEmpleado(empleadoId);
        return new RostroEstadoDto(empleadoId, e.getMetodoChecada(), tieneConsentimiento(empleadoId), rs.size(),
                rs.isEmpty() ? null : rs.get(rs.size() - 1).getModelo(),
                rs.isEmpty() ? null : rs.get(rs.size() - 1).getCreadoEn(),
                rs.stream().map(EmpleadoRostro::getAngulo).filter(a -> a != null).toList());
    }

    /** Borra todas las plantillas (retiro de consentimiento o rostro mal registrado) y pasa al empleado a PIN. */
    public RostroEstadoDto borrar(Long empleadoId, String motivo) {
        Empleado e = empleado(empleadoId);
        int borradas = rostroRepository.borrarDeEmpleado(empleadoId);
        e = empleado(empleadoId); // el borrado limpia el contexto de persistencia
        if (e.getMetodoChecada() != MetodoChecada.PIN) {
            e.setMetodoChecada(MetodoChecada.PIN);
            empleadoRepository.saveAndFlush(e);
        }
        bitacora.registrar("BORRADO_ROSTRO", "empleado", empleadoId, Map.of("plantillas", borradas),
                Map.of("plantillas", 0, "motivo", motivo.trim()));
        return estado(empleadoId);
    }

    private boolean tieneConsentimiento(Long empleadoId) {
        return firmaRepository.conConsentimientoBiometrico(empleadoId);
    }

    private Empleado empleado(Long id) {
        return empleadoRepository.findById(id).orElseThrow(() -> BusinessException.notFound("El empleado no existe."));
    }
}
