package mx.com.checador.dispositivo;

import lombok.RequiredArgsConstructor;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.security.CurrentUserService;
import mx.com.checador.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * PIN para salir del modo kiosco en las tablets. Se guarda la huella PBKDF2-SHA256 (no el PIN) y la misma
 * huella viaja a las tablets, que lo revisan sin internet. Formato: "pbkdf2-sha256$iteraciones$sal$huella".
 */
@Service
@Transactional
@RequiredArgsConstructor
public class SalidaKioscoService {

    static final int ITERACIONES = 20_000;
    private static final int BYTES_SAL = 16;
    private static final int BITS_HUELLA = 256;

    private final JdbcTemplate jdbc;
    private final CurrentUserService currentUser;
    private final BitacoraService bitacora;
    private final SecureRandom random = new SecureRandom();

    public record EstadoDto(boolean configurado, Instant actualizadoEn, String actualizadoPor) {
    }

    @Transactional(readOnly = true)
    public EstadoDto estado() {
        List<EstadoDto> r = jdbc.query("""
                SELECT e.kiosco_salida IS NOT NULL, e.kiosco_salida_en, u.correo
                FROM empresa e
                LEFT JOIN usuario u ON u.empresa_id = e.empresa_id AND u.usuario_id = e.kiosco_salida_por
                WHERE e.empresa_id = ?
                """, (rs, i) -> new EstadoDto(rs.getBoolean(1),
                rs.getTimestamp(2) == null ? null : rs.getTimestamp(2).toInstant(), rs.getString(3)),
                TenantContext.require());
        return r.isEmpty() ? new EstadoDto(false, null, null) : r.get(0);
    }

    public EstadoDto guardar(String pin) {
        if (pin == null || !pin.matches("^[0-9]{4,8}$")) {
            throw BusinessException.unprocessable("El PIN debe tener de 4 a 8 números.");
        }
        if (pin.chars().distinct().count() == 1 || "0123456789".contains(pin) || "9876543210".contains(pin)) {
            throw BusinessException.unprocessable("Ese PIN es muy fácil de adivinar. Usa otro.");
        }
        boolean habia = estado().configurado();
        jdbc.update("UPDATE empresa SET kiosco_salida = ?, kiosco_salida_en = now(), kiosco_salida_por = ? WHERE empresa_id = ?",
                huella(pin), currentUser.usuarioIdOpcional().orElse(null), TenantContext.require());
        bitacora.registrar(habia ? "SALIDA_KIOSCO_CAMBIADA" : "SALIDA_KIOSCO_CONFIGURADA", "empresa",
                TenantContext.require(), Map.of("configurado", habia), Map.of("configurado", true));
        return estado();
    }

    public EstadoDto quitar() {
        jdbc.update("UPDATE empresa SET kiosco_salida = NULL, kiosco_salida_en = now(), kiosco_salida_por = ? WHERE empresa_id = ?",
                currentUser.usuarioIdOpcional().orElse(null), TenantContext.require());
        bitacora.registrar("SALIDA_KIOSCO_QUITADA", "empresa", TenantContext.require(),
                Map.of("configurado", true), Map.of("configurado", false));
        return estado();
    }

    /** Para la configuración de la tablet: la huella, o null si no hay PIN. */
    @Transactional(readOnly = true)
    public String paraTablet() {
        List<String> r = jdbc.queryForList("SELECT kiosco_salida FROM empresa WHERE empresa_id = ?", String.class,
                TenantContext.require());
        return r.isEmpty() ? null : r.get(0);
    }

    private String huella(String pin) {
        byte[] sal = new byte[BYTES_SAL];
        random.nextBytes(sal);
        try {
            PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), sal, ITERACIONES, BITS_HUELLA);
            byte[] h = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            Base64.Encoder b64 = Base64.getEncoder();
            return "pbkdf2-sha256$" + ITERACIONES + "$" + b64.encodeToString(sal) + "$" + b64.encodeToString(h);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("No se pudo calcular la huella del PIN", e);
        }
    }
}
