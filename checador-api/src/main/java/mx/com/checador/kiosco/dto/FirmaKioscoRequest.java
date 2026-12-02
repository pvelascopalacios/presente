package mx.com.checador.kiosco.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import mx.com.checador.domain.empleado.MetodoChecada;

public record FirmaKioscoRequest(
        @NotBlank @Pattern(regexp = "^[0-9]{1,8}$") String numeroEmpleado,
        @NotBlank @Pattern(regexp = "^[0-9]{4,6}$") String pin,
        @NotNull(message = "Falta la versión del acuerdo.") Long acuerdoVersionId,
        @NotNull(message = "Elige cómo vas a checar.") MetodoChecada metodoElegido,
        boolean consentimientoBiometrico,
        boolean aceptaAcuerdo) {
}
