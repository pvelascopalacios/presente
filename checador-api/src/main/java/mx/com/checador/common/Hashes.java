package mx.com.checador.common;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

public final class Hashes {

    private static final SecureRandom RANDOM = new SecureRandom();
    /** Sin 0/O, 1/I/L para que se pueda dictar sin errores. */
    private static final char[] ALFABETO_CODIGO = "ABCDEFGHJKMNPQRSTUVWXYZ23456789".toCharArray();

    private Hashes() {
    }

    public static String sha256Hex(String valor) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(valor.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(h);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Token aleatorio de 32 bytes en Base64 URL. */
    public static String tokenAleatorio() {
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    /** Código de vinculación de 8 caracteres, p. ej. "K7MQ-4TZP". */
    public static String codigoVinculacion() {
        StringBuilder sb = new StringBuilder(9);
        for (int i = 0; i < 8; i++) {
            if (i == 4) {
                sb.append('-');
            }
            sb.append(ALFABETO_CODIGO[RANDOM.nextInt(ALFABETO_CODIGO.length)]);
        }
        return sb.toString();
    }

    /** Normaliza lo que se teclea en la tablet: mayúsculas, sin espacios ni guiones. */
    public static String normalizarCodigo(String codigo) {
        return codigo == null ? "" : codigo.toUpperCase().replaceAll("[^A-Z0-9]", "");
    }
}
