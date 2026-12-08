package mx.com.checador.empleado.dto;

import jakarta.validation.constraints.*;
import mx.com.checador.domain.empleado.MetodoChecada;

import java.time.LocalDate;

public record EmpleadoRequest(
        @NotBlank(message = "El número de empleado es obligatorio.")
        @Pattern(regexp = "^[0-9]{1,8}$", message = "Solo dígitos, máximo 8.")
        String numeroEmpleado,
        @NotBlank(message = "El nombre es obligatorio.") @Size(max = 80) String nombre,
        @NotBlank(message = "El apellido paterno es obligatorio.") @Size(max = 80) String apellidoPaterno,
        @Size(max = 80) String apellidoMaterno,
        @Email(message = "El correo no es válido.") @Size(max = 160) String correo,
        @Pattern(regexp = "^$|^[0-9 +()-]{7,20}$", message = "El teléfono no es válido.") String telefono,
        @NotNull(message = "La fecha de ingreso es obligatoria.") @PastOrPresent(message = "La fecha de ingreso no puede ser futura.")
        LocalDate fechaIngreso,
        @NotNull(message = "La sucursal es obligatoria.") Long sucursalId,
        Long areaId,
        Long puestoId,
        Long jefeId,
        MetodoChecada metodoChecada,
        /** Registro patronal propio; vacío = el de su sucursal. */
        Long registroPatronalId,
        @Size(max = 20) String nss,
        @Size(max = 20) String curp,
        @Size(max = 20) String rfc) {
}
