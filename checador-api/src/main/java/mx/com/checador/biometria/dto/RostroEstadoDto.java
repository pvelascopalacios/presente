package mx.com.checador.biometria.dto;

import mx.com.checador.domain.empleado.MetodoChecada;

import java.time.Instant;
import java.util.List;

/** Sin datos biométricos: solo cuántas plantillas hay y de cuándo. */
public record RostroEstadoDto(Long empleadoId, MetodoChecada metodoChecada, boolean consentimientoBiometrico,
                              int plantillas, String modelo, Instant ultimaAlta, List<String> angulos) {
}
