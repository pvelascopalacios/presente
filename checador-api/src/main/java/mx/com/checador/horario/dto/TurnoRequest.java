package mx.com.checador.horario.dto;

import jakarta.validation.constraints.*;

import java.time.LocalTime;
import java.util.List;

public record TurnoRequest(
        @NotBlank(message = "El nombre es obligatorio.") @Size(max = 80) String nombre,
        /** Fijo: entrada. Por día: desde qué hora se puede entrar. Por semana: no se usa. */
        LocalTime horaEntrada,
        /** Fijo: salida. En los flexibles no se usa (se calcula). */
        LocalTime horaSalida,
        @NotNull @Min(value = 0, message = "Mínimo 0.") @Max(value = 120, message = "Máximo 120 minutos.") Integer toleranciaMin,
        @NotNull @Min(value = 0, message = "Mínimo 0.") @Max(value = 240, message = "Máximo 240 minutos.") Integer comidaMin,
        /** ISO: 1 = lunes … 7 = domingo. Los días que no aparecen son de descanso. */
        @NotEmpty(message = "Indica al menos un día laborable.")
        List<@NotNull @Min(1) @Max(7) Integer> diasLaborables,
        /** FIJA o CHECADA. Null = no cambia (pantallas anteriores). */
        @Pattern(regexp = "FIJA|CHECADA", message = "Elige cómo se maneja la comida.") String comidaModo,
        @Min(value = 0, message = "Mínimo 0.") @Max(value = 60, message = "Máximo 60 minutos.") Integer comidaToleranciaMin,
        /** Con comida checada: entre qué horas se sale a comer. */
        LocalTime comidaDesde,
        LocalTime comidaHasta,
        /** FIJO, DIA o SEMANA. Null = FIJO (pantallas anteriores). */
        @Pattern(regexp = "FIJO|DIA|SEMANA", message = "Elige el tipo de horario.") String horarioTipo,
        /** Por día: hasta qué hora se puede entrar sin retardo. */
        LocalTime entradaHasta,
        /** Por día: minutos de trabajo al día, sin comida. */
        @Min(value = 60, message = "Mínimo 1 hora.") @Max(value = 960, message = "Máximo 16 horas.") Integer minutosDia,
        /** Por semana: minutos de trabajo a la semana. */
        @Min(value = 60, message = "Mínimo 1 hora.") @Max(value = 4320, message = "Máximo 72 horas.") Integer minutosSemana) {
}
