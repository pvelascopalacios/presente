package mx.com.checador.privacidad.dto;

import java.time.Instant;
import java.time.LocalDate;

public record RevocacionDto(Long revocacionId, LocalDate fechaSolicitud, String medio, String nota,
                            String registradoPor, Instant registradoEn) {
}
