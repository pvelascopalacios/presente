package mx.com.checador.checada.dto;

/**
 * Reglas del reconocimiento facial, para que el panel explique cada similitud.
 * coincidencia o más: automática · entre dudoso y coincidencia: por revisar · menos de dudoso: pide PIN.
 */
public record UmbralesRostroDto(double coincidencia, double dudoso, double suplantacion, String modelo) {
}
