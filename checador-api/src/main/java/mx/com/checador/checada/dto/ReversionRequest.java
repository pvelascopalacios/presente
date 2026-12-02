package mx.com.checador.checada.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ReversionRequest(
        @NotBlank(message = "Explica por qué se revierte.") @Size(min = 5, max = 500, message = "Explica el motivo (5 a 500 caracteres).")
        String motivo) {
}
