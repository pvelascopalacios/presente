package mx.com.checador.analitica;

import java.time.LocalDate;
import java.util.List;

/** Lo que muestra la pantalla de analítica. Las horas van en minutos; la puntualidad en porcentaje (null = sin datos). */
public final class AnaliticaDtos {

    private AnaliticaDtos() {
    }

    /** ULTIMOS_6, ULTIMOS_12 o ANIO (enero al último mes cerrado). */
    public enum Periodo {
        ULTIMOS_6, ULTIMOS_12, ANIO
    }

    public enum Agrupar {
        SUCURSAL, AREA
    }

    public record Filtro(Periodo periodo, Agrupar agrupar, Long sucursalId, Long areaId, Long razonSocialId,
                         Long registroPatronalId) {
    }

    /** Totales de un mes (mes = "2026-11"). */
    public record MesDto(String mes, int personas, int diasConEntrada, int puntuales, Double puntualidad,
                         int retardos, int faltas, int minutosExtra, int personasConExtra) {
    }

    /** El último mes cerrado contra el anterior. */
    public record ResumenDto(MesDto actual, MesDto anterior) {
    }

    public record GrupoDto(Long id, String nombre, int personas, Double puntualidad, int retardos, int faltas,
                           int minutosExtra) {
    }

    /** Retardos por día de la semana (1 = lunes) y hora de entrada del turno. */
    public record CeldaDto(int dia, int hora, int retardos) {
    }

    public record PersonaDto(Long empleadoId, String numero, String nombre, String sucursal, int retardos,
                             int faltas, int minutosRetardo) {
    }

    public record AnaliticaDto(LocalDate desde, LocalDate hasta, String agrupar, ResumenDto resumen,
                               List<MesDto> meses, List<GrupoDto> grupos, List<CeldaDto> mapa,
                               List<PersonaDto> personas) {
    }
}
