package mx.com.checador.auth.dto;

/** Respuesta de login y refresh. */
public record SesionDto(
        String accessToken,
        String refreshToken,
        long expiraEnSegundos,
        UsuarioSesionDto usuario) {
}
