package mx.com.checador.checada.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import mx.com.checador.domain.checada.TipoChecada;

import java.time.LocalDateTime;

/**
 * Corrección de hora directa (RH o contador): queda aplicada al momento, con rastro.
 * Con checadaId: cambia la hora de esa checada (la original se anula y se da de alta la nueva).
 * Sin checadaId: agrega una checada que faltó (tipoChecada obligatorio).
 * fechaHora es la hora local de la sucursal del empleado.
 */
public record CorreccionDirectaRequest(
        @NotNull(message = "Falta el empleado.") Long empleadoId,
        Long checadaId,
        TipoChecada tipoChecada,
        @NotNull(message = "Indica la fecha y hora correctas.") LocalDateTime fechaHora,
        @NotBlank(message = "El motivo es obligatorio.") @Size(min = 5, max = 500, message = "Explica el motivo (5 a 500 caracteres).")
        String motivo) {
}
