package mx.com.checador.biometria;

import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Cifra las plantillas de rostro con AES-256-GCM.
 * Formato guardado: nonce (12 bytes) + texto cifrado + tag (16 bytes).
 * El dato asociado (empresa|empleado|modelo) amarra cada plantilla a su dueño:
 * copiarla a otro empleado hace que no se pueda descifrar.
 */
@Component
public class BiometriaCrypto {

    private static final int NONCE = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public BiometriaCrypto(BiometriaProperties props) {
        byte[] k;
        try {
            k = Base64.getDecoder().decode(props.clave() == null ? "" : props.clave().trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("BIOMETRIA_KEY no es Base64 válido");
        }
        if (k.length != 32) {
            throw new IllegalStateException("BIOMETRIA_KEY debe ser de 32 bytes (Base64 de 44 caracteres)");
        }
        this.key = new SecretKeySpec(k, "AES");
    }

    public byte[] cifrar(byte[] plano, String asociado) {
        try {
            byte[] nonce = new byte[NONCE];
            random.nextBytes(nonce);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            c.updateAAD(asociado.getBytes(StandardCharsets.UTF_8));
            byte[] cifrado = c.doFinal(plano);
            return ByteBuffer.allocate(NONCE + cifrado.length).put(nonce).put(cifrado).array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("No se pudo cifrar la plantilla", e);
        }
    }

    public byte[] descifrar(byte[] guardado, String asociado) {
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, guardado, 0, NONCE));
            c.updateAAD(asociado.getBytes(StandardCharsets.UTF_8));
            return c.doFinal(guardado, NONCE, guardado.length - NONCE);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("No se pudo descifrar la plantilla", e);
        }
    }

    public static String asociado(Long empresaId, Long empleadoId, String modelo) {
        return empresaId + "|" + empleadoId + "|" + modelo;
    }
}
