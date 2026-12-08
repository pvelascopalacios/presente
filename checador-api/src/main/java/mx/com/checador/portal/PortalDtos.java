package mx.com.checador.portal;

import jakarta.validation.constraints.*;
import mx.com.checador.incidencia.dto.IncidenciaDto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Tipos del portal del empleado (lo que ve el empleado y lo que ve RH sobre su acceso). */
public final class PortalDtos {

    private PortalDtos() {
    }

    private static final String CLAVE = "^[a-z0-9][a-z0-9-]{1,39}$";

    // ---------------------------------------------------------------- entrar

    public record LoginRequest(
            @NotBlank @Pattern(regexp = CLAVE, message = "La dirección no es válida.") String clave,
            @NotBlank(message = "Escribe tu número de empleado.") @Size(max = 8) String numero,
            @NotBlank(message = "Escribe tu contraseña.") @Size(max = 200) String password) {
    }

    public record InvitacionRequest(
            @NotBlank @Pattern(regexp = CLAVE, message = "La dirección no es válida.") String clave,
            @NotBlank @Size(max = 100) String token) {
    }

    public record ActivarRequest(
            @NotBlank @Pattern(regexp = CLAVE, message = "La dirección no es válida.") String clave,
            @NotBlank @Size(max = 100) String token,
            @NotBlank(message = "Escribe tu contraseña.") @Size(min = 8, max = 200, message = "La contraseña debe tener al menos 8 caracteres.")
            String password) {
    }

    /** A quién saluda la página de la invitación. */
    public record InvitacionDto(String nombre, String numero, String empresa) {
    }

    public record SesionDto(String token, Instant expiraEn, EmpleadoDto empleado) {
    }

    public record EmpleadoDto(String numero, String nombre, String nombreCorto, String empresa, String sucursal,
                              String puesto, LocalDate fechaIngreso) {
    }

    // ---------------------------------------------------------------- consultar

    /** Un día del empleado, sin datos internos de RH. */
    public record DiaDto(LocalDate fecha, String estado, String turno, String entrada, String salida,
                         int minutosTrabajados, int minutosRetardo, int minutosExtra, String incidencia,
                         boolean aclaracionPendiente) {
    }

    public record SemanaDto(LocalDate desde, LocalDate hasta, int minutosTrabajados, int retardos, int minutosExtra,
                            int faltas, List<DiaDto> dias) {
    }

    public record VacacionesDto(int disponibles, int enTramite, int tomados, int ganados, int aniosCumplidos,
                                LocalDate proximoAniversario, int diasProximoPeriodo, List<IncidenciaDto> vacaciones) {
    }

    public record ResumenDto(EmpleadoDto empleado, DiaDto hoy, SemanaDto semana, VacacionesDto vacaciones,
                             List<SolicitudDto> solicitudes) {
    }

    /** Incidencias y aclaraciones del empleado, en una sola lista. tipo: INCIDENCIA o ACLARACION. */
    public record SolicitudDto(String tipo, Long id, String titulo, LocalDate desde, LocalDate hasta, int dias,
                               String estado, String detalle, String respuesta, Instant creadoEn, boolean cancelable) {
    }

    public record TipoDto(Long tipoIncidenciaId, String nombre, boolean requiereFolio, boolean descuentaVacaciones) {
    }

    // ---------------------------------------------------------------- pedir

    public record PedirRequest(
            @NotNull(message = "Elige qué necesitas.") Long tipoIncidenciaId,
            @NotNull(message = "Elige la fecha de inicio.") LocalDate fechaInicio,
            @NotNull(message = "Elige la fecha de fin.") LocalDate fechaFin,
            @Size(max = 40) String folio,
            @Size(max = 500, message = "El comentario admite hasta 500 caracteres.") String comentario) {
    }

    public record AclaracionRequest(
            @NotNull(message = "Elige el día.") LocalDate fecha,
            @NotBlank(message = "Cuéntanos qué no cuadra.") @Size(min = 5, max = 600, message = "Escribe entre 5 y 600 caracteres.")
            String mensaje) {
    }

    // ---------------------------------------------------------------- lado de RH

    /** estado: SIN_ACCESO, INVITADO, ACTIVO o DESACTIVADO. */
    public record AccesoDto(String estado, Instant invitacionExpira, Instant activadoEn, Instant ultimoAcceso) {
    }

    public record InvitacionCreadaDto(String liga, Instant expira, String nombre, String telefono) {
    }

    public record AclaracionDto(Long aclaracionId, Long empleadoId, String numeroEmpleado, String nombre, LocalDate fecha,
                                String mensaje, String estado, String respuesta, Instant creadoEn, Instant respondidoEn) {
    }

    public record ResponderRequest(
            @NotBlank(message = "Escribe la respuesta.") @Size(min = 2, max = 600) String respuesta) {
    }
}
