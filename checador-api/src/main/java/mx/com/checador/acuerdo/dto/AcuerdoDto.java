package mx.com.checador.acuerdo.dto;

import java.time.Instant;
import java.time.LocalDate;

public record AcuerdoDto(Long acuerdoVersionId, String version, String titulo, String texto, String textoHash,
                         LocalDate vigenteDesde, boolean vigente, Instant creadoEn) {
}
