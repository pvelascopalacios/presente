package mx.com.checador.kiosco

import android.content.Context

/**
 * Versión de Google Play: la app no se instala a sí misma (lo prohíben las políticas de la tienda);
 * las versiones nuevas llegan por Play. Existe solo para que MainActivity compile igual en las dos variantes.
 */
object Instalador {
    fun instalar(context: Context, ruta: String) {
        throw UnsupportedOperationException("En la versión de la tienda las actualizaciones llegan por Google Play.")
    }
}
