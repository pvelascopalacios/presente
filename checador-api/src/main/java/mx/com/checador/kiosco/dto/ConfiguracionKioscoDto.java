package mx.com.checador.kiosco.dto;

/** modo: TABLET, CUADRILLA o PERSONAL. En modo PERSONAL vienen los datos del dueño del celular. */
public record ConfiguracionKioscoDto(
        String codigoDispositivo, Long sucursalId, String sucursal, String zonaHoraria,
        String modelo, int dimension, double umbralCoincidencia, double umbralDudoso, double umbralSuplantacion,
        long reboteSegundos, int heartbeatSegundos, int plantillasSegundos,
        String modo, Long empleadoId, String numeroEmpleado, String empleado, String metodoChecada) {
}
