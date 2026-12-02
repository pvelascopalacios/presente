package mx.com.checador.checada.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import mx.com.checador.domain.checada.ChecadaRevision;

public record RevisionRequest(
        @NotNull(message = "Indica si se confirma o se rechaza.") ChecadaRevision.Estado estado,
        @Size(max = 500) String comentario) {
}
