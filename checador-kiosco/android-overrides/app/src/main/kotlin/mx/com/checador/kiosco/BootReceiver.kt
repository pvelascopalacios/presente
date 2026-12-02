package mx.com.checador.kiosco

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Abre el checador al encender la tablet. En los celulares (personal o de cuadrilla) no hace nada:
 * ahí la app se abre solo cuando alguien quiere checar.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (MainActivity.modo(context) != "TABLET") return
        val i = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(i)
    }
}
