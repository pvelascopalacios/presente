package mx.com.checador.aviso;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import org.springframework.mail.MailException;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;

/**
 * Manda los correos por SMTP. En desarrollo apunta a Mailpit (docker-compose); en producción a Resend u otro
 * proveedor, solo con variables de entorno (MAIL_HOST, MAIL_PORT, MAIL_USER, MAIL_PASSWORD).
 */
@Component
@RequiredArgsConstructor
class CorreoSender {

    private final JavaMailSender mail;
    private final AvisosProperties props;

    void enviar(Mensaje m) throws MailException {
        try {
            MimeMessage mime = mail.createMimeMessage();
            MimeMessageHelper h = new MimeMessageHelper(mime, true, StandardCharsets.UTF_8.name());
            h.setFrom(new InternetAddress(props.remitente(), m.remitenteNombre(), StandardCharsets.UTF_8.name()));
            h.setTo(m.para());
            if (m.responderA() != null && !m.responderA().isBlank()) {
                h.setReplyTo(m.responderA());
            }
            h.setSubject(m.asunto());
            h.setText(m.texto(), m.html());
            // Gmail y Outlook muestran su botón de "cancelar suscripción" con esta cabecera.
            if (m.ligaBaja() != null) {
                mime.setHeader("List-Unsubscribe", "<" + m.ligaBaja() + ">");
            }
            mail.send(mime);
        } catch (MessagingException | UnsupportedEncodingException ex) {
            throw new MailPreparationException("No se pudo armar el correo", ex);
        }
    }
}
