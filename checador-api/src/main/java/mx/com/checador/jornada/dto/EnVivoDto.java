package mx.com.checador.jornada.dto;

import java.time.LocalDate;
import java.util.List;

/** Tablero en vivo: quién está dentro ahora y cómo va el día. */
public record EnVivoDto(
        LocalDate fecha,
        String hora,
        int dentro,
        int salieron,
        int porLlegar,
        int sinLlegar,
        int conIncidencia,
        int retardos,
        long alertasAbiertas,
        List<EnVivoEmpleadoDto> empleados) {
}
