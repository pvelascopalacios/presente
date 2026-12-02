package mx.com.checador.contador.dto;

import java.time.Instant;

/** Una empresa cliente del contador con los números del día. activo=false: la empresa está pausada. */
public record ContadorEmpresaDto(
        Long empresaId, String clave, String nombre, boolean activo,
        long empleados, long sucursales, long checadasHoy, long porRevisar, long rechazadas,
        Instant ultimaChecada) {
}
