package mx.com.checador.publico;

import java.time.Instant;

public record AvisoPublicoDto(String empresa, int version, String texto, Instant publicadoEn) {
}
