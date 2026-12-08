package mx.com.checador.fiscal;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

public final class FiscalDtos {

    private FiscalDtos() {
    }

    /** sucursales: nombres de las sucursales que lo tienen por defecto. personas: empleados activos con este registro. */
    public record RegistroDto(Long registroPatronalId, Long razonSocialId, String clave, String descripcion, boolean activo,
                              List<String> sucursales, int personas) {
    }

    public record RazonSocialDto(Long razonSocialId, String nombre, String rfc, boolean principal, boolean activo,
                                 int personas, List<RegistroDto> registros) {
    }

    public record RazonSocialRequest(
            @NotBlank(message = "Escribe la razón social.") @Size(min = 2, max = 200) String nombre,
            @Pattern(regexp = "^$|^[A-ZÑ&a-zñ]{3,4}[0-9]{6}[A-Za-z0-9]{3}$", message = "El RFC no es válido (12 o 13 caracteres).")
            String rfc) {
    }

    public record RegistroRequest(
            @NotNull(message = "Elige la razón social.") Long razonSocialId,
            @NotBlank(message = "Escribe el registro patronal.")
            @Pattern(regexp = "^[A-Za-z][0-9]{10}$", message = "El registro patronal es una letra y 10 números, por ejemplo Y5412345105.")
            String clave,
            @Size(max = 120) String descripcion) {
    }

    /** Lo fiscal que le toca a un empleado (su registro o el de su sucursal). */
    public record DatosFiscales(Long registroPatronalId, String registroPatronal, Long razonSocialId, String razonSocial,
                                String rfcPatron, String nss, String curp, String rfc, boolean registroPropio) {
        public static final DatosFiscales VACIO = new DatosFiscales(null, null, null, null, null, null, null, null, false);
    }
}
