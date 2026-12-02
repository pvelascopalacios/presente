package mx.com.checador.jornada;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Parámetros del motor de jornada (application.yml → checador.jornada).
 *
 * @param extraMinimaMin       minutos extra por debajo de este número no cuentan como tiempo extra
 *                             (evitan que salir 3 minutos tarde sume un "día con extra").
 * @param comidaDesdeHoras     con una sola entrada y salida, se descuenta la comida del turno solo si
 *                             el tiempo trabajado llega a estas horas.
 * @param horasMaxTurno        una entrada sin salida por más de estas horas se da por "sin salida".
 * @param cercaLimitePorciento porcentaje del tope semanal de extra a partir del cual se avisa.
 * @param diasCierre           cuántos días hacia atrás recalcula la tarea de cierre (por si llegaron
 *                             checadas guardadas sin conexión).
 */
@ConfigurationProperties(prefix = "checador.jornada")
public record JornadaProperties(
        int extraMinimaMin,
        int comidaDesdeHoras,
        int horasMaxTurno,
        int cercaLimitePorciento,
        int diasCierre) {
}
