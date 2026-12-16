package mx.com.checador.catalogo.dto;

import java.time.LocalDate;

/** Nueva fecha de inicio de operación; null quita el límite (cuentan todos los días). */
public record InicioOperacionRequest(LocalDate fecha) {
}
