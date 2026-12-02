package mx.com.checador.consola.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Una empresa vista desde la consola.
 *
 * @param estadoPago   AL_CORRIENTE, POR_VENCER, VENCIDO, EN_PRUEBA, SUSPENDIDA o SIN_PLAN
 * @param diasCobro    días para el próximo cobro (negativo: días de atraso)
 * @param suspensionEl día en que se suspende sola si no paga (null si no aplica)
 * @param tabletsRenta equipos activos rentados (tablets y celulares de cuadrilla): con ellos se cobra la renta
 * @param tablets      equipos activos (tablets y celulares de cuadrilla, rentados o propios)
 * @param tabletsCapturadas número que se capturaba a mano antes de marcar cada equipo; si no coincide con
 *                     los rentados, la consola lo avisa una vez
 */
public record EmpresaConsolaDto(
        Long empresaId,
        String clave,
        String direccionPanel,
        String nombre,
        String razonSocial,
        String nombreComercial,
        String rfc,
        String zonaHoraria,
        boolean activo,
        Instant creadoEn,
        String plan,
        int tabletsRenta,
        String periodicidad,
        LocalDate pruebaHasta,
        LocalDate proximoCobro,
        boolean suspensionAutomatica,
        int diasGracia,
        String suspendidaMotivo,
        Instant suspendidaEn,
        long empleados,
        Integer limiteEmpleados,
        long sucursales,
        long tablets,
        Instant tabletUltimaConexion,
        LocalDate ultimoPago,
        String adminCorreo,
        BigDecimal mensualidad,
        BigDecimal rentaTablets,
        BigDecimal totalMensual,
        String estadoPago,
        Integer diasCobro,
        LocalDate suspensionEl,
        long equiposPropios,
        int tabletsCapturadas) {
}
