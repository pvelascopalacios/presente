import 'package:flutter/services.dart';

/// Puente con MainActivity (Kotlin) para fijar la app en pantalla (lock task).
/// Con la app como propietaria del dispositivo el bloqueo es total; sin eso, Android
/// usa la "fijación de pantalla" y pide confirmación una vez.
class ModoKiosco {
  static const _canal = MethodChannel('mx.com.checador.kiosco/kiosco');

  static Future<bool> esPropietario() async {
    try {
      return await _canal.invokeMethod<bool>('esPropietario') ?? false;
    } catch (_) {
      return false;
    }
  }

  static Future<void> activar() async {
    try {
      await _canal.invokeMethod('activar');
    } catch (_) {}
  }

  /// Avisa a Android si es tablet o celular (personal o de cuadrilla): el celular no se abre solo al encender.
  static Future<void> registrarModo(String modo) async {
    try {
      await _canal.invokeMethod('modo', {'modo': modo});
    } catch (_) {}
  }

  static Future<void> desactivar() async {
    try {
      await _canal.invokeMethod('desactivar');
    } catch (_) {}
  }
}
