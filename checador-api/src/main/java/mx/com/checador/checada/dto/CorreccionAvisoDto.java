package mx.com.checador.checada.dto;

/**
 * Corrección que se le muestra al trabajador en la tablet para que diga si está de acuerdo.
 * antes/despues ya vienen redactados ("Entrada 24/11 · 8:40" → "8:00"); despues = null en una anulación.
 */
public record CorreccionAvisoDto(Long correccionId, String titulo, String antes, String despues, String motivo,
                                 String corrigio) {
}
