package mx.com.checador.kiosco.dto;

import java.time.LocalDate;

public record AcuerdoKioscoDto(Long acuerdoVersionId, String version, String titulo, String texto, LocalDate vigenteDesde) {
}
