package mx.com.checador.movil.dto;

import jakarta.validation.constraints.NotNull;

public record MovilPermisoRequest(@NotNull(message = "Indica si puede checar desde su celular.") Boolean permitido) {
}
