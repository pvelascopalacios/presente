package mx.com.checador.gafete;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public final class GafeteDtos {

    private GafeteDtos() {
    }

    public record ConfiguracionDto(boolean activo) {
    }

    public record ConfiguracionRequest(@NotNull Boolean activo) {
    }

    /** Lo que muestra la ficha: gafete vigente (null si aún no se imprime) y foto de la credencial. */
    public record GafeteEmpleadoDto(Integer version, Instant desde, String fotoUrl, boolean puedeTomarDeChecada) {
    }

    /** Credenciales a imprimir: de unos empleados, o de una sucursal (o de toda la empresa si ambos van vacíos). */
    public record CredencialesRequest(@Size(max = 2000) List<Long> empleadoIds, Long sucursalId) {
    }
}
