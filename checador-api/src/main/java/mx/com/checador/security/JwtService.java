package mx.com.checador.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import mx.com.checador.domain.seguridad.Usuario;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/**
 * Firma y lee los JWT (HS256).
 * Claims: sub = usuario_id, emp = empresa_id, rol, typ = access | refresh, jti (refresh).
 */
@Service
public class JwtService {

    public static final String ISSUER = "checador-api";
    public static final String CLAIM_EMPRESA = "emp";
    public static final String CLAIM_ROL = "rol";
    public static final String CLAIM_TIPO = "typ";
    /** true mientras el usuario tenga una contraseña temporal: la API solo le permite cambiarla. */
    public static final String CLAIM_CAMBIAR_PASSWORD = "cpw";
    /** Permisos del usuario que no es administrador (nombres de Permiso). */
    public static final String CLAIM_PERMISOS = "per";
    /** true en los tokens de la consola (superadministradores): no llevan empresa. */
    public static final String CLAIM_PLATAFORMA = "plt";
    public static final String ROL_SUPERADMIN = "SUPERADMIN";
    /** Token del contador para elegir empresa (sin empresa). Dentro de una empresa usa una sesión normal con rol CONTADOR. */
    public static final String ROL_CONTADOR_DESPACHO = "CONTADOR_DESPACHO";

    private final JwtProperties props;
    private final JwtEncoder encoder;
    private final JwtDecoder accessDecoder;
    private final JwtDecoder refreshDecoder;

    public JwtService(JwtProperties props) {
        if (props.secret() == null || props.secret().getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("JWT_SECRET debe tener al menos 32 caracteres");
        }
        this.props = props;
        SecretKey key = new SecretKeySpec(props.secret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        this.accessDecoder = decoder(key, "access");
        this.refreshDecoder = decoder(key, "refresh");
    }

    private static JwtDecoder decoder(SecretKey key, String tipo) {
        NimbusJwtDecoder d = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        d.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(ISSUER),
                new JwtClaimValidator<String>(CLAIM_TIPO, tipo::equals)));
        return d;
    }

    /** Decoder que usa Spring Security para las peticiones con Bearer. */
    public JwtDecoder accessDecoder() {
        return accessDecoder;
    }

    public long accessSegundos() {
        return props.accessMinutes() * 60L;
    }

    public Instant refreshExpira(Instant ahora) {
        return ahora.plus(props.refreshDays(), ChronoUnit.DAYS);
    }

    public String emitirAcceso(Usuario u, Instant ahora, java.util.Collection<String> permisos) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(u.getUsuarioId().toString())
                .issuedAt(ahora)
                .expiresAt(ahora.plusSeconds(accessSegundos()))
                .claim(CLAIM_EMPRESA, u.getEmpresaId())
                .claim(CLAIM_ROL, u.getRol().name())
                .claim(CLAIM_TIPO, "access")
                .claim(CLAIM_CAMBIAR_PASSWORD, Boolean.TRUE.equals(u.getDebeCambiarPassword()))
                .claim(CLAIM_PERMISOS, List.copyOf(permisos))
                .build();
        return firmar(claims);
    }

    public String emitirRefresh(Usuario u, UUID jti, Instant ahora, Instant expira) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(u.getUsuarioId().toString())
                .id(jti.toString())
                .issuedAt(ahora)
                .expiresAt(expira)
                .claim(CLAIM_EMPRESA, u.getEmpresaId())
                .claim(CLAIM_TIPO, "refresh")
                .build();
        return firmar(claims);
    }

    /** Token de la consola: sin empresa, rol SUPERADMIN y sin token de renovación (al vencer, se vuelve a entrar). */
    public String emitirAccesoConsola(Long adminId, String correo, Instant ahora, int minutos) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(adminId.toString())
                .issuedAt(ahora)
                .expiresAt(ahora.plusSeconds(minutos * 60L))
                .claim(CLAIM_ROL, ROL_SUPERADMIN)
                .claim(CLAIM_TIPO, "access")
                .claim(CLAIM_PLATAFORMA, true)
                .claim("correo", correo)
                .build();
        return firmar(claims);
    }

    /** Token del contador: sin empresa; solo sirve en /api/contador/**. */
    public String emitirAccesoContador(Long contadorId, String correo, Instant ahora, int minutos) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(contadorId.toString())
                .issuedAt(ahora)
                .expiresAt(ahora.plusSeconds(minutos * 60L))
                .claim(CLAIM_ROL, ROL_CONTADOR_DESPACHO)
                .claim(CLAIM_TIPO, "access")
                .claim(CLAIM_PLATAFORMA, true)
                .claim("correo", correo)
                .build();
        return firmar(claims);
    }

    /** Rol del token del portal del empleado (no es un usuario del panel). */
    public static final String ROL_EMPLEADO = "EMPLEADO";

    /** Token del portal del empleado: de una empresa, pero solo sirve en /api/portal/**. subject = empleadoId. */
    public String emitirAccesoEmpleado(Long empleadoId, Long empresaId, Instant ahora, int minutos) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(empleadoId.toString())
                .issuedAt(ahora)
                .expiresAt(ahora.plusSeconds(minutos * 60L))
                .claim(CLAIM_EMPRESA, empresaId)
                .claim(CLAIM_ROL, ROL_EMPLEADO)
                .claim(CLAIM_TIPO, "access")
                .build();
        return firmar(claims);
    }

    public static boolean esEmpleado(Jwt jwt) {
        return ROL_EMPLEADO.equals(jwt.getClaimAsString(CLAIM_ROL));
    }

    /** Prefijo de API al que puede entrar un token sin empresa. */
    public static String prefijoPlataforma(Jwt jwt) {
        return ROL_CONTADOR_DESPACHO.equals(jwt.getClaimAsString(CLAIM_ROL)) ? "/api/contador/" : "/api/consola/";
    }

    public static boolean esPlataforma(Jwt jwt) {
        return Boolean.TRUE.equals(jwt.getClaimAsBoolean(CLAIM_PLATAFORMA));
    }

    /** Lanza JwtException si la firma, el emisor, la vigencia o el tipo no son válidos. */
    public Jwt leerRefresh(String token) {
        return refreshDecoder.decode(token);
    }

    public static Long empresaId(Jwt jwt) {
        Object v = jwt.getClaim(CLAIM_EMPRESA);
        return v instanceof Number n ? n.longValue() : Long.valueOf(v.toString());
    }

    private String firmar(JwtClaimsSet claims) {
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
