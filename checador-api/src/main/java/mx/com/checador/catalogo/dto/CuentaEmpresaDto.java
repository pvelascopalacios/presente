package mx.com.checador.catalogo.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Lo que la empresa ve de su cuenta en el panel: su plan, su prueba gratis y desde cuándo cuenta la operación.
 *
 * @param plan             BASICO, NEGOCIO, PYME, EMPRESA o null (sin plan)
 * @param mensualidad      precio del plan al mes, sin IVA (según sus empleados activos)
 * @param pruebaHasta      último día de la prueba gratis (null = no está en prueba)
 * @param proximoCobro     siguiente cobro (null = sin plan)
 * @param inicioOperacion  desde este día se calculan jornadas (null = sin límite)
 */
public record CuentaEmpresaDto(String plan, BigDecimal mensualidad, LocalDate pruebaHasta, LocalDate proximoCobro,
                               LocalDate inicioOperacion) {
}
