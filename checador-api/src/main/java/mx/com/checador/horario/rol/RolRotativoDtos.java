package mx.com.checador.horario.rol;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

public final class RolRotativoDtos {

    private RolRotativoDtos() {
    }

    /** turnoId null = descanso. */
    public record PasoDto(int posicion, Long turnoId, String turno, String horario) {
    }

    public record GrupoDto(Long grupoId, String nombre, LocalDate fechaInicio, boolean activo, int personas) {
    }

    /** tipo: DIAS (cada paso es un día) o SEMANAS (cada paso es una semana de lunes a domingo). */
    public record RolDto(Long rolId, String nombre, String tipo, boolean activo, List<PasoDto> pasos,
                         List<GrupoDto> grupos, int personas, boolean tiene24Horas) {
    }

    public record GrupoRequest(
            Long grupoId,
            @NotBlank(message = "Ponle nombre al grupo.") @Size(max = 30) String nombre,
            @NotNull(message = "Elige cuándo empieza el grupo.") LocalDate fechaInicio,
            Boolean activo) {
    }

    public record RolRequest(
            @NotBlank(message = "Ponle nombre al rol.") @Size(min = 2, max = 80, message = "El nombre va de 2 a 80 caracteres.")
            String nombre,
            @NotNull @Pattern(regexp = "DIAS|SEMANAS", message = "Elige cómo rota.") String tipo,
            /** Un turno por paso; null = descanso. */
            @NotEmpty(message = "Agrega al menos un paso al ciclo.") @Size(max = 60, message = "El ciclo admite hasta 60 pasos.")
            List<Long> pasos,
            @NotEmpty(message = "Agrega al menos un grupo.") @Size(max = 26) List<@Valid GrupoRequest> grupos) {
    }

    /** Lo que toca a cada grupo cada día (vista de calendario). */
    public record CeldaDto(LocalDate fecha, Long turnoId, String turno, String horario, boolean descanso) {
    }

    public record FilaCalendarioDto(Long grupoId, String grupo, List<CeldaDto> dias) {
    }

    public record CalendarioDto(LocalDate desde, LocalDate hasta, List<FilaCalendarioDto> grupos) {
    }
}
