package mx.com.checador.reporte.medida;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.LocalDate;
import java.util.List;

/** Tipos que viajan entre el panel y la API del "Reporte a tu medida". */
public final class ReporteMedidaDtos {

    private ReporteMedidaDtos() {
    }

    /** Una columna del catálogo, para armar la pantalla. */
    public record ColumnaDto(String id, String titulo, String grupo, String nivel, String encabezado) {
    }

    public record ColumnaElegida(
            @NotNull ColumnaReporte id,
            @Size(max = 40, message = "El encabezado admite hasta 40 caracteres.") String encabezado) {
    }

    /** La forma del reporte (lo que se guarda en una plantilla). */
    public record Config(
            @NotNull(message = "Elige si es un renglón por día o por empleado.") ColumnaReporte.Nivel nivel,
            @NotEmpty(message = "Elige al menos una columna.") @Size(max = 40, message = "Máximo 40 columnas.")
            List<@Valid ColumnaElegida> columnas,
            /** DECIMAL (8.50) o HHMM (8:30). */
            @NotBlank @Pattern(regexp = "DECIMAL|HHMM") String formatoHoras,
            /** COMA o PUNTO_Y_COMA. */
            @NotBlank @Pattern(regexp = "COMA|PUNTO_Y_COMA") String separador) {
    }

    public record GenerarRequest(
            @NotNull @Valid Config config,
            @NotNull(message = "Elige la fecha de inicio.") LocalDate desde,
            @NotNull(message = "Elige la fecha de fin.") LocalDate hasta,
            /** Vacío = todas las sucursales. */
            Long sucursalId,
            /** Vacío = todas las razones sociales. */
            Long razonSocialId,
            /** Vacío = todos los registros patronales. */
            Long registroPatronalId) {
    }

    public record VistaPreviaDto(List<String> encabezados, List<List<String>> filas, int total) {
    }

    public record PlantillaDto(Long plantillaId, String nombre, Config config) {
    }

    public record PlantillaRequest(
            @NotBlank(message = "Ponle nombre a la plantilla.") @Size(min = 2, max = 80) String nombre,
            @NotNull @Valid Config config) {
    }
}
