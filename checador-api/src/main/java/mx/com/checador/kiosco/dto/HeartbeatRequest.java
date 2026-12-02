package mx.com.checador.kiosco.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

public record HeartbeatRequest(
        @Size(max = 30) String versionApp,
        @Min(0) @Max(100) Integer bateria,
        @Min(0) Integer pendientesCola) {
}
