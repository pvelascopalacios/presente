package mx.com.checador.empleado.dto;

import mx.com.checador.domain.empleado.MetodoChecada;

import java.time.LocalDate;

/** Nunca incluye el PIN; solo si tiene uno. */
public record EmpleadoDto(
        Long empleadoId,
        String numeroEmpleado,
        String nombre,
        String apellidoPaterno,
        String apellidoMaterno,
        String nombreCompleto,
        String correo,
        String telefono,
        LocalDate fechaIngreso,
        LocalDate fechaBaja,
        Long sucursalId,
        String sucursal,
        Long areaId,
        String area,
        Long puestoId,
        String puesto,
        Long jefeId,
        String jefe,
        MetodoChecada metodoChecada,
        boolean tienePin,
        Boolean activo,
        /** Dado de baja: hasta cuándo se conservan checadas y fotos (un año después de la baja, art. 804 LFT). */
        LocalDate conservarHasta,
        /** Ya pasó el plazo y las fotos siguen guardadas. */
        boolean puedeDepurarFotos,
        java.time.Instant fotosDepuradasEn,
        /** Registro patronal propio (null = toma el de su sucursal). */
        Long registroPatronalId,
        /** El que le toca de verdad (el suyo o el de su sucursal), con su razón social. */
        String registroPatronal,
        String razonSocial,
        String rfcPatron,
        String nss,
        String curp,
        String rfc) {
}
