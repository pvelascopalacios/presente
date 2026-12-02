package mx.com.checador.kiosco;

import lombok.RequiredArgsConstructor;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.empleado.Empleado;
import mx.com.checador.domain.empleado.EmpleadoRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Valida el PIN del empleado con bloqueo por intentos.
 * Se llama dentro de un @Transactional(noRollbackFor = BusinessException.class)
 * para que el contador de intentos se guarde aunque la respuesta sea error.
 */
@Component
@RequiredArgsConstructor
public class PinService {

    private final EmpleadoRepository empleadoRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${checador.kiosco.pin-max-intentos:5}")
    private int maxIntentos;

    @Value("${checador.kiosco.pin-bloqueo-minutos:5}")
    private int bloqueoMinutos;

    /** Devuelve el empleado activo con ese número si el PIN es correcto. */
    public Empleado verificar(String numeroEmpleado, String pin) {
        Empleado e = empleadoRepository.porNumero(numeroEmpleado.trim())
                .filter(x -> Boolean.TRUE.equals(x.getActivo()))
                .orElseThrow(() -> BusinessException.notFound("No hay un empleado activo con ese número."));
        Instant ahora = Instant.now();

        if (e.getPinBloqueadoHasta() != null && e.getPinBloqueadoHasta().isAfter(ahora)) {
            long min = Math.max(1, ChronoUnit.MINUTES.between(ahora, e.getPinBloqueadoHasta()) + 1);
            throw new BusinessException(HttpStatus.LOCKED,
                    "PIN bloqueado por varios intentos. Espera " + min + " min o pide ayuda a Recursos Humanos.");
        }
        if (e.getPinHash() == null) {
            throw BusinessException.unprocessable("No tienes PIN registrado. Pídelo a Recursos Humanos.");
        }
        if (!passwordEncoder.matches(pin, e.getPinHash())) {
            int intentos = e.getPinIntentos() + 1;
            if (intentos >= maxIntentos) {
                e.setPinIntentos((short) 0);
                e.setPinBloqueadoHasta(ahora.plus(bloqueoMinutos, ChronoUnit.MINUTES));
                empleadoRepository.save(e);
                throw new BusinessException(HttpStatus.LOCKED,
                        "PIN bloqueado por varios intentos. Espera " + bloqueoMinutos + " min o pide ayuda a Recursos Humanos.");
            }
            e.setPinIntentos((short) intentos);
            empleadoRepository.save(e);
            // 422 y no 401: la tablet usa 401 para "token de la tablet inválido" y reintenta; un PIN mal no se debe reintentar.
            throw BusinessException.unprocessable("PIN incorrecto. Te quedan " + (maxIntentos - intentos) + " intentos.");
        }
        if (e.getPinIntentos() != 0 || e.getPinBloqueadoHasta() != null) {
            e.setPinIntentos((short) 0);
            e.setPinBloqueadoHasta(null);
            empleadoRepository.save(e);
        }
        return e;
    }
}
