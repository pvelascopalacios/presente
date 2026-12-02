package mx.com.checador.consola.dto;

import java.time.Instant;
import java.util.List;

/** Contador visto desde la consola. pendienteActivar: aún no cambia su contraseña temporal. */
public record ContadorConsolaDto(
        Long contadorId, String nombre, String correo, boolean activo, boolean pendienteActivar, boolean bloqueado,
        Instant ultimoAcceso, Instant creadoEn, List<EmpresaNombreDto> empresas) {
}
