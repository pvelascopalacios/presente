package mx.com.checador.checada.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import mx.com.checador.domain.checada.ChecadaCorreccion;
import mx.com.checador.domain.checada.TipoChecada;

import java.time.LocalDateTime;

/**
 * ALTA: empleadoId + tipoChecada + fechaHora (hora local de la sucursal del empleado).
 * ANULACION: empleadoId + checadaId.
 * Cambio de hora: un ALTA con reemplazaChecadaId; al aprobarse también se anula esa checada.
 */
public record CorreccionRequest(
        @NotNull(message = "Falta el empleado.") Long empleadoId,
        @NotNull(message = "Indica si es alta o anulación.") ChecadaCorreccion.Tipo tipo,
        Long checadaId,
        TipoChecada tipoChecada,
        LocalDateTime fechaHora,
        Long reemplazaChecadaId,
        @NotBlank(message = "El motivo es obligatorio.") @Size(min = 5, max = 500, message = "Explica el motivo (5 a 500 caracteres).")
        String motivo) {
}
