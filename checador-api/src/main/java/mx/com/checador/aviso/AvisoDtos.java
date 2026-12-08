package mx.com.checador.aviso;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class AvisoDtos {

    private AvisoDtos() {
    }

    /** Un aviso: si el usuario puede recibirlo (por sus permisos) y si lo tiene activo. */
    public record OpcionDto(boolean disponible, boolean activo) {
    }

    /** equipos: tablets y celulares de cuadrilla sin conexión; equiposMinutos: tras cuánto tiempo se avisa. */
    public record MisAvisosDto(String correo, String alcance, OpcionDto resumenDia, int resumenHora, String resumenDias,
                               OpcionDto extra, OpcionDto solicitudes, OpcionDto semanal, String remitente,
                               OpcionDto equipos, int equiposMinutos) {
    }

    public record MisAvisosRequest(
            boolean resumenDia,
            @NotNull(message = "Elige la hora del resumen.")
            @Min(value = 5, message = "El resumen sale entre las 5:00 y las 14:00.")
            @Max(value = 14, message = "El resumen sale entre las 5:00 y las 14:00.")
            Integer resumenHora,
            @NotNull(message = "Elige los días del resumen.")
            @Pattern(regexp = "LUN_VIE|LUN_SAB|TODOS", message = "Días no válidos.")
            String resumenDias,
            boolean extra,
            boolean solicitudes,
            boolean semanal,
            /** Null = no cambia (pantallas anteriores que no lo mandan). */
            Boolean equipos,
            /** 15, 30, 60 o 120. Null = no cambia. */
            Integer equiposMinutos) {
    }

    public record CorreoEmpresaDto(String remitenteNombre, String responderA, String nombrePorDefecto,
                                   String direccion) {
    }

    public record CorreoEmpresaRequest(
            @Size(max = 80, message = "El nombre del remitente admite hasta 80 caracteres.")
            String remitenteNombre,
            @Email(message = "El correo para respuestas no es válido.")
            @Size(max = 120, message = "El correo admite hasta 120 caracteres.")
            String responderA) {
    }

    /** Lo que ve la página pública de baja. */
    public record BajaDto(String empresa, String correo, String tipo, boolean confirmada) {
    }
}
