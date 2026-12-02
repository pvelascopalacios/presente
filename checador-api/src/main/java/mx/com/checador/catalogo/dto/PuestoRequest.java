package mx.com.checador.catalogo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PuestoRequest(@NotBlank(message = "El nombre es obligatorio.") @Size(max = 120) String nombre) {
}
