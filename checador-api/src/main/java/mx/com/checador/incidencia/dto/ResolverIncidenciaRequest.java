package mx.com.checador.incidencia.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ResolverIncidenciaRequest(
        @NotNull(message = "Indica si se aprueba o se rechaza.") Boolean aprobar,
        @Size(max = 500, message = "El comentario no puede pasar de 500 caracteres.") String comentario) {
}
