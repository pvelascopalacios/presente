package mx.com.checador.catalogo.dto;

import jakarta.validation.constraints.NotNull;

public record EstadoRequest(@NotNull(message = "Indica si queda activo o inactivo.") Boolean activo) {
}
