package mx.com.checador.contacto;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Límite de solicitudes por hora, en memoria (un solo servidor). Al reiniciar la API se reinicia la cuenta,
 * lo cual está bien: solo frena el abuso, no lleva estadísticas.
 */
@Component
@RequiredArgsConstructor
class LimitadorContacto {

    private static final Duration VENTANA = Duration.ofHours(1);
    private static final int MAX_CONEXIONES = 10_000;

    private final ContactoProperties props;
    private final Clock reloj = Clock.systemUTC();
    private final Map<String, Deque<Instant>> porIp = new ConcurrentHashMap<>();
    private final Deque<Instant> global = new ArrayDeque<>();

    /** true si se permite una solicitud más de esta conexión; si sí, la cuenta. */
    synchronized boolean permitir(String ip) {
        Instant ahora = reloj.instant();
        Instant limite = ahora.minus(VENTANA);
        limpiar(global, limite);
        if (global.size() >= props.maxGlobalHora()) {
            return false;
        }
        if (porIp.size() > MAX_CONEXIONES) {
            porIp.values().forEach(d -> limpiar(d, limite));
            porIp.values().removeIf(Deque::isEmpty);
        }
        Deque<Instant> lista = porIp.computeIfAbsent(ip, k -> new ArrayDeque<>());
        limpiar(lista, limite);
        if (lista.size() >= props.maxPorIpHora()) {
            return false;
        }
        lista.addLast(ahora);
        global.addLast(ahora);
        return true;
    }

    private static void limpiar(Deque<Instant> d, Instant limite) {
        while (!d.isEmpty() && d.peekFirst().isBefore(limite)) {
            d.pollFirst();
        }
    }
}
