package mx.com.checador.checada.dto;

import jakarta.validation.constraints.NotNull;

public record EnteradoRequest(@NotNull Long empleadoId, @NotNull Boolean deAcuerdo) {
}
