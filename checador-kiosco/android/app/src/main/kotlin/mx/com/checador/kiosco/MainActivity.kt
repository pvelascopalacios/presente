package mx.com.checador.kiosco

import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {

    private val canal = "mx.com.checador.kiosco/kiosco"

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, canal).setMethodCallHandler { call, result ->
            when (call.method) {
                "esPropietario" -> result.success(esPropietario())
                "activar" -> {
                    activarKiosco()
                    result.success(null)
                }
                "instalar" -> {
                    val ruta = call.argument<String>("ruta")
                    if (ruta == null) {
                        result.error("sin_ruta", "Falta la ruta del APK.", null)
                    } else {
                        // Copiar ~150 MB tarda: fuera del hilo de la pantalla.
                        Thread {
                            try {
                                Instalador.instalar(applicationContext, ruta)
                                runOnUiThread { result.success(true) }
                            } catch (e: Exception) {
                                runOnUiThread { result.error("instalar", e.message, null) }
                            }
                        }.start()
                    }
                }
                "desactivar" -> {
                    try {
                        stopLockTask()
                    } catch (_: Exception) {
                    }
                    result.success(null)
                }
                else -> result.notImplemented()
            }
        }
    }

    private fun dpm() = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager

    private fun esPropietario(): Boolean = dpm().isDeviceOwnerApp(packageName)

    /** Con propietario del dispositivo: bloqueo total sin confirmación. Sin él: fijación de pantalla. */
    private fun activarKiosco() {
        if (esPropietario()) {
            val admin = ComponentName(this, AdminReceiver::class.java)
            dpm().setLockTaskPackages(admin, arrayOf(packageName))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                dpm().setLockTaskFeatures(admin, DevicePolicyManager.LOCK_TASK_FEATURE_NONE)
            }
        }
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        if (am.lockTaskModeState == ActivityManager.LOCK_TASK_MODE_NONE) {
            try {
                startLockTask()
            } catch (_: Exception) {
            }
        }
    }
}
