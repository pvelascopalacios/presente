package mx.com.checador.kiosco.dto;

/** modo: TABLET, CUADRILLA o PERSONAL. En modo PERSONAL vienen los datos del dueño del celular. */
public record ConfiguracionKioscoDto(
        String codigoDispositivo, Long sucursalId, String sucursal, String zonaHoraria,
        String modelo, int dimension, double umbralCoincidencia, double umbralDudoso, double umbralSuplantacion,
        long reboteSegundos, int heartbeatSegundos, int plantillasSegundos,
        String modo, Long empleadoId, String numeroEmpleado, String empleado, String metodoChecada,
        /** APAGADA, SOSPECHA o SIEMPRE: cuándo pedir el gesto de la prueba de vida (la sucursal manda sobre la empresa). */
        String pruebaVida,
        /** Zona de checado de la sucursal; null si está apagada o la sucursal no tiene punto. Solo la usan los celulares. */
        ZonaKioscoDto zona,
        /** Se puede checar mostrando el gafete con QR (tablets y celulares de cuadrilla). */
        boolean gafeteActivo,
        /** Huella del PIN para salir del modo kiosco ("pbkdf2-sha256$iteraciones$sal$huella"); null si no hay o no es tablet. */
        String salidaKiosco) {
}
