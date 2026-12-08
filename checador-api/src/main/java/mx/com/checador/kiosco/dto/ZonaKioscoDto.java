package mx.com.checador.kiosco.dto;

/** Zona de checado que el celular aplica antes de abrir la cámara. modo: MARCAR o BLOQUEAR. */
public record ZonaKioscoDto(double latitud, double longitud, int radioM, String modo) {
}
