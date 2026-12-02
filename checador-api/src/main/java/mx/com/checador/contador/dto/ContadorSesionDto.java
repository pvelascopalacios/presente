package mx.com.checador.contador.dto;

/** Sesión del contador para elegir empresa. Dentro de una empresa usa una sesión normal del panel. */
public record ContadorSesionDto(String accessToken, long expiraEnSegundos, ContadorDto contador) {
}
