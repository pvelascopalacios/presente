package mx.com.checador.contacto;

import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mx.com.checador.aviso.AvisosProperties;
import mx.com.checador.common.BusinessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Guarda cada solicitud del formulario de la página principal y avisa por correo a soporte.
 * Primero se guarda: si el correo falla, la solicitud no se pierde (queda con correo_enviado = false).
 * Sin @Transactional a propósito: la tabla no es de una empresa (no lleva RLS ni empresa en sesión).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ContactoService {

    static final Map<String, String> MOTIVOS = Map.of(
            "DEMO", "Demostración",
            "PREGUNTA", "Pregunta",
            "SOPORTE", "Soporte");
    static final Set<String> EMPLEADOS = Set.of("1-5", "6-10", "11-25", "26-50", "50+");

    private static final Pattern CORREO = Pattern.compile("^[^\\s@]{1,64}@[^\\s@]{1,100}\\.[^\\s@]{2,20}$");
    private static final Pattern CONTROL = Pattern.compile("[\\p{Cntrl}&&[^\\n]]");
    private static final ZoneId MEXICO = ZoneId.of("America/Mexico_City");
    private static final DateTimeFormatter FECHA =
            DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy, HH:mm", Locale.forLanguageTag("es-MX"));

    private final JdbcTemplate jdbc;
    private final JavaMailSender mail;
    private final AvisosProperties avisos;
    private final ContactoProperties props;

    /** Datos ya revisados y limpios. */
    record Solicitud(String motivo, String nombre, String empresa, String telefono, String correo,
                     String empleados, String mensaje) {
    }

    public void recibir(ContactoRequest req) {
        Solicitud s = revisar(req);
        Long id = jdbc.queryForObject("""
                INSERT INTO solicitud_contacto (motivo, nombre, empresa, telefono, correo, empleados, mensaje)
                VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING solicitud_id""", Long.class,
                s.motivo(), s.nombre(), s.empresa(), s.telefono(), s.correo(), s.empleados(), s.mensaje());
        try {
            enviarCorreo(id, s);
            jdbc.update("UPDATE solicitud_contacto SET correo_enviado = true WHERE solicitud_id = ?", id);
        } catch (Exception e) {
            // La solicitud ya quedó guardada; el visitante no tiene por qué ver este error.
            log.warn("Solicitud de contacto {} guardada, pero no se pudo mandar el correo: {}", id, e.getMessage());
        }
    }

    static Solicitud revisar(ContactoRequest r) {
        String motivo = linea(r.motivo(), 20).toUpperCase(Locale.ROOT);
        if (!MOTIVOS.containsKey(motivo)) {
            throw BusinessException.badRequest("Elige en qué te ayudamos.");
        }
        String nombre = linea(r.nombre(), 120);
        if (nombre.length() < 2) {
            throw BusinessException.badRequest("Escribe tu nombre.");
        }
        String empresa = linea(r.empresa(), 160);
        if (empresa.isEmpty()) {
            throw BusinessException.badRequest("Escribe el nombre de tu empresa.");
        }
        String telefono = linea(r.telefono(), 30);
        int digitos = telefono.replaceAll("\\D", "").length();
        if (digitos < 10 || digitos > 15 || !telefono.matches("[0-9+()\\-. ]+")) {
            throw BusinessException.badRequest("Escribe un teléfono o WhatsApp de 10 dígitos.");
        }
        String correo = linea(r.correo(), 160).toLowerCase(Locale.ROOT);
        if (correo.isEmpty()) {
            correo = null;
        } else if (!CORREO.matcher(correo).matches()) {
            throw BusinessException.badRequest("Revisa tu correo, o déjalo vacío.");
        }
        String empleados = null;
        if ("DEMO".equals(motivo)) {
            empleados = linea(r.empleados(), 10);
            if (!EMPLEADOS.contains(empleados)) {
                throw BusinessException.badRequest("Elige cuántos empleados tienen.");
            }
        }
        String mensaje = texto(r.mensaje(), 2000);
        if ("SOPORTE".equals(motivo) && mensaje.length() < 5) {
            throw BusinessException.badRequest("Cuéntanos qué necesitas en el mensaje.");
        }
        if (!Boolean.TRUE.equals(r.aceptaPrivacidad())) {
            throw BusinessException.badRequest("Para contactarte necesitamos que aceptes el aviso de privacidad.");
        }
        return new Solicitud(motivo, nombre, empresa, telefono, correo, empleados, mensaje.isEmpty() ? null : mensaje);
    }

    /** Una línea: sin saltos ni caracteres de control (no pueden colarse en el asunto del correo). */
    static String linea(String v, int max) {
        if (v == null) {
            return "";
        }
        String s = v.replaceAll("[\\r\\n\\t]+", " ");
        s = CONTROL.matcher(s).replaceAll("").replaceAll(" {2,}", " ").strip();
        return s.length() > max ? s.substring(0, max).strip() : s;
    }

    /** Texto de varias líneas, sin caracteres de control. */
    static String texto(String v, int max) {
        if (v == null) {
            return "";
        }
        String s = CONTROL.matcher(v.replace("\r\n", "\n").replace('\r', '\n')).replaceAll("").strip();
        return s.length() > max ? s.substring(0, max).strip() : s;
    }

    static String asunto(Solicitud s) {
        String base = MOTIVOS.get(s.motivo()) + ": " + s.empresa();
        return s.empleados() == null ? base : base + " (" + s.empleados().replace("50+", "más de 50") + " empleados)";
    }

    private void enviarCorreo(Long id, Solicitud s) throws Exception {
        Map<String, String> filas = new LinkedHashMap<>();
        filas.put("Motivo", MOTIVOS.get(s.motivo()));
        filas.put("Nombre", s.nombre());
        filas.put("Empresa", s.empresa());
        filas.put("WhatsApp o teléfono", s.telefono());
        filas.put("Correo", s.correo() == null ? "No lo dejó" : s.correo());
        if (s.empleados() != null) {
            filas.put("Empleados", s.empleados().replace("50+", "más de 50"));
        }
        filas.put("Recibida", ZonedDateTime.now(MEXICO).format(FECHA) + " (folio " + id + ")");

        StringBuilder html = new StringBuilder("<!doctype html><html lang=\"es\"><body style=\"margin:0;"
                + "background:#f3f5f8;font-family:Segoe UI,Roboto,Helvetica,Arial,sans-serif;color:#16202c\">"
                + "<div style=\"max-width:560px;margin:0 auto;padding:24px 16px\">"
                + "<div style=\"background:#fff;border-radius:12px;padding:24px\">"
                + "<h1 style=\"margin:0 0 16px;font-size:20px\">" + e(asunto(s)) + "</h1>"
                + "<table role=\"presentation\" style=\"width:100%;border-collapse:collapse;font-size:15px\">");
        StringBuilder texto = new StringBuilder(asunto(s)).append("\n\n");
        filas.forEach((k, v) -> {
            html.append("<tr><td style=\"padding:6px 0;color:#5f6b7a;width:40%;vertical-align:top\">").append(e(k))
                    .append("</td><td style=\"padding:6px 0\">").append(e(v)).append("</td></tr>");
            texto.append(k).append(": ").append(v).append('\n');
        });
        html.append("</table>");
        if (s.mensaje() != null) {
            html.append("<p style=\"margin:16px 0 4px;color:#5f6b7a;font-size:13px\">Mensaje</p>")
                    .append("<p style=\"margin:0;white-space:pre-wrap;font-size:15px\">").append(e(s.mensaje()))
                    .append("</p>");
            texto.append("\nMensaje:\n").append(s.mensaje()).append('\n');
        }
        String pie = s.correo() == null ? "No dejó correo: contáctalo por teléfono o WhatsApp."
                : "Si respondes este correo, la respuesta le llega a " + s.correo() + ".";
        html.append("<p style=\"margin:20px 0 0;color:#5f6b7a;font-size:13px\">").append(e(pie))
                .append("</p></div><p style=\"color:#5f6b7a;font-size:12px;padding:12px 4px\">")
                .append("Formulario de presentechecador.mx</p></div></body></html>");
        texto.append('\n').append(pie).append("\n--\nFormulario de presentechecador.mx\n");

        MimeMessage mime = mail.createMimeMessage();
        MimeMessageHelper h = new MimeMessageHelper(mime, true, StandardCharsets.UTF_8.name());
        h.setFrom(new InternetAddress(avisos.remitente(), "Presente · Página web", StandardCharsets.UTF_8.name()));
        h.setTo(props.destino());
        if (s.correo() != null) {
            h.setReplyTo(new InternetAddress(s.correo(), s.nombre(), StandardCharsets.UTF_8.name()));
        }
        h.setSubject(asunto(s));
        h.setText(texto.toString(), html.toString());
        mail.send(mime);
    }

    private static String e(String v) {
        return v.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
