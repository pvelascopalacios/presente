package mx.com.checador.consola.dto;

/** Sesión de la consola: solo token de acceso. Al vencer, se vuelve a entrar. */
public record ConsolaSesionDto(String accessToken, long expiraEnSegundos, AdminConsolaDto admin) {
}
