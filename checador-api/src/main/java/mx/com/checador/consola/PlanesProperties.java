package mx.com.checador.consola;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;

/**
 * Precios de los planes (sin IVA). Cambiarlos aquí cambia lo que calcula la consola;
 * los pagos ya registrados no se tocan.
 *
 * @param basicoPrecio     plan Básico, al mes
 * @param basicoMax        empleados máximos del plan Básico
 * @param negocioPrecio    plan Negocio, al mes
 * @param negocioMax       empleados máximos del plan Negocio
 * @param pymePrecio       plan Pyme, al mes
 * @param pymeMax          empleados máximos del plan Pyme
 * @param empresaPrecio    plan Empresa, al mes
 * @param empresaIncluidos empleados incluidos en el plan Empresa
 * @param empleadoExtra    precio por empleado arriba de los incluidos (plan Empresa)
 * @param tabletRenta      renta de una tablet, al mes
 * @param instalacion      instalación y capacitación, pago único
 * @param mesesAnual       meses que se cobran en el pago anual (10 = dos meses gratis)
 */
@ConfigurationProperties(prefix = "checador.planes")
public record PlanesProperties(BigDecimal basicoPrecio, int basicoMax, BigDecimal negocioPrecio, int negocioMax,
                               BigDecimal pymePrecio, int pymeMax,
                               BigDecimal empresaPrecio, int empresaIncluidos, BigDecimal empleadoExtra,
                               BigDecimal tabletRenta, BigDecimal instalacion, int mesesAnual) {

    /** Mensualidad del plan para cierto número de empleados (sin tablets). */
    public BigDecimal mensualidad(String plan, long empleados) {
        if (plan == null) {
            return BigDecimal.ZERO;
        }
        return switch (plan) {
            case "BASICO" -> basicoPrecio;
            case "NEGOCIO" -> negocioPrecio;
            case "PYME" -> pymePrecio;
            case "EMPRESA" -> empresaPrecio.add(
                    empleadoExtra.multiply(BigDecimal.valueOf(Math.max(0, empleados - empresaIncluidos))));
            default -> BigDecimal.ZERO;
        };
    }

    public BigDecimal rentaTablets(int tablets) {
        return tabletRenta.multiply(BigDecimal.valueOf(Math.max(0, tablets)));
    }

    /** Límite de empleados del plan; null en el plan Empresa (no tiene tope, cobra extra). */
    public Integer limite(String plan) {
        if (plan == null) {
            return null;
        }
        return switch (plan) {
            case "BASICO" -> basicoMax;
            case "NEGOCIO" -> negocioMax;
            case "PYME" -> pymeMax;
            default -> null;
        };
    }

    /** Plan sugerido para cierto número de empleados. */
    public String sugerido(long empleados) {
        if (empleados <= basicoMax) {
            return "BASICO";
        }
        if (empleados <= negocioMax) {
            return "NEGOCIO";
        }
        return empleados <= pymeMax ? "PYME" : "EMPRESA";
    }
}
