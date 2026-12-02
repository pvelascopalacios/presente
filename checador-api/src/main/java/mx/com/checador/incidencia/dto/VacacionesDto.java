package mx.com.checador.incidencia.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Saldo de vacaciones (art. 76 LFT, reforma 2023). disponibles = ganados + ajustes − tomados − enTramite.
 * Solo cuentan como ganados los años de servicio ya cumplidos.
 */
public record VacacionesDto(
        Long empleadoId,
        String numeroEmpleado,
        String nombre,
        LocalDate fechaIngreso,
        int aniosCumplidos,
        int ganados,
        int ajustes,
        int tomados,
        int enTramite,
        int disponibles,
        LocalDate proximoAniversario,
        int diasProximoPeriodo,
        List<Periodo> periodos,
        List<IncidenciaDto> vacaciones,
        List<Ajuste> ajustesDetalle) {

    public record Periodo(int anio, LocalDate cumplido, int dias) {
    }

    public record Ajuste(Long ajusteId, int dias, String motivo, java.time.Instant creadoEn) {
    }
}
