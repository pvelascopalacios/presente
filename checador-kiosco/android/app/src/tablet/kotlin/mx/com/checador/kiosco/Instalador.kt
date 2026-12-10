package mx.com.checador.kiosco

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log
import java.io.File

/**
 * Instala la versión nueva de la app con el instalador de paquetes de Android (PackageInstaller).
 *
 * - Propietaria del dispositivo (bloqueo total): Android la instala sin preguntar.
 * - Sin eso: Android pide confirmar; [InstaladorReceiver] abre esa confirmación.
 *   La app solo lo llama con el kiosco en pausa (PIN de RH), porque con la pantalla fijada
 *   Android no deja abrir otras ventanas.
 * Al terminar, Android cierra la app y [BootReceiver] la vuelve a abrir (MY_PACKAGE_REPLACED).
 */
object Instalador {

    const val ACCION = "mx.com.checador.kiosco.RESULTADO_INSTALACION"

    /** Copia el APK a una sesión de instalación y la confirma. Tarda unos segundos: llamar fuera del hilo principal. */
    fun instalar(context: Context, ruta: String) {
        val apk = File(ruta)
        require(apk.isFile) { "No existe el APK descargado." }
        val instalador = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // Android 12+: si se puede, sin pedir confirmación (la decide Android, no la app).
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val id = instalador.createSession(params)
        try {
            instalador.openSession(id).use { sesion ->
                apk.inputStream().use { entrada ->
                    sesion.openWrite("presente.apk", 0, apk.length()).use { salida ->
                        entrada.copyTo(salida, 1 shl 16)
                        sesion.fsync(salida)
                    }
                }
                val aviso = Intent(context, InstaladorReceiver::class.java).setAction(ACCION)
                // MUTABLE: Android escribe en el intent el resultado de la instalación.
                val banderas = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
                val pendiente = PendingIntent.getBroadcast(context, id, aviso, banderas)
                sesion.commit(pendiente.intentSender)
            }
        } catch (e: Exception) {
            try {
                instalador.abandonSession(id)
            } catch (_: Exception) {
            }
            throw e
        }
    }
}

/** Recibe el resultado de [Instalador]: si Android pide confirmar, abre la pantalla de confirmación. */
class InstaladorReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Instalador.ACCION) return
        when (val estado = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmar: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                confirmar?.let {
                    it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(it)
                }
            }
            PackageInstaller.STATUS_SUCCESS -> Log.i("Presente", "Actualización instalada")
            else -> Log.w(
                "Presente",
                "No se instaló la actualización ($estado): " +
                    intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
            )
        }
    }
}
