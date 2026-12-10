package mx.com.checador.contacto;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import mx.com.checador.common.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Formulario de contacto de presentechecador.mx, sin sesión. Caddy lo publica en el dominio principal
 * (misma dirección que la página), así que no necesita CORS.
 */
@RestController
@RequestMapping("/api/publico/contacto")
@RequiredArgsConstructor
public class ContactoController {

    private final ContactoService service;
    private final LimitadorContacto limitador;

    @PostMapping
    public ResponseEntity<ApiResponse<Void>> enviar(@RequestBody ContactoRequest req, HttpServletRequest http) {
        // Campo invisible lleno: es un robot. Se le responde igual que a una persona, para no darle pistas.
        if (req.sitio() != null && !req.sitio().isBlank()) {
            return ApiResponses.ok(List.of("Recibimos tu solicitud."));
        }
        if (!limitador.permitir(ip(http))) {
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS,
                    "Recibimos varias solicitudes desde tu conexión. Intenta en una hora o escríbenos a soporte@presentechecador.mx.");
        }
        service.recibir(req);
        return ApiResponses.ok(List.of("Recibimos tu solicitud."));
    }

    /**
     * La API solo se alcanza a través de Caddy, que pone la IP real del visitante en X-Forwarded-For
     * (y descarta la que mande el visitante). Se toma la última, que es la que agregó Caddy.
     */
    static String ip(HttpServletRequest http) {
        String xff = http.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            String[] partes = xff.split(",");
            return partes[partes.length - 1].strip();
        }
        return http.getRemoteAddr();
    }
}
