import 'dart:convert';
import 'dart:math';

import 'package:flutter_secure_storage/flutter_secure_storage.dart';

/// Token de la tablet y llave local de cifrado, en el almacén seguro de Android (Keystore).
class SecureStore {
  static const _storage = FlutterSecureStorage(aOptions: AndroidOptions(encryptedSharedPreferences: true));
  static const _kToken = 'dispositivo_token';
  static const _kLlave = 'llave_local';
  static const _kInfo = 'dispositivo_info';
  static const _kZona = 'zona_checado';
  static const _kSalida = 'salida_kiosco';

  static Future<String?> token() => _storage.read(key: _kToken);

  static Future<void> guardarToken(String token, Map<String, dynamic> info) async {
    await _storage.write(key: _kToken, value: token);
    await _storage.write(key: _kInfo, value: jsonEncode(info));
  }

  static Future<Map<String, dynamic>?> info() async {
    final s = await _storage.read(key: _kInfo);
    return s == null ? null : jsonDecode(s) as Map<String, dynamic>;
  }

  static Future<void> borrarVinculacion() async {
    await _storage.delete(key: _kToken);
    await _storage.delete(key: _kInfo);
    await _storage.delete(key: _kZona);
    await _storage.delete(key: _kSalida);
  }

  /// Zona de checado de la sucursal (para revisarla aunque el celular abra sin red). Null = sin zona.
  static Future<Map<String, dynamic>?> zona() async {
    try {
      final s = await _storage.read(key: _kZona);
      return s == null ? null : jsonDecode(s) as Map<String, dynamic>;
    } catch (_) {
      return null;
    }
  }

  static Future<void> guardarZona(Map<String, dynamic>? zona) async {
    if (zona == null) {
      await _storage.delete(key: _kZona);
    } else {
      await _storage.write(key: _kZona, value: jsonEncode(zona));
    }
  }

  /// Huella del PIN para salir del modo kiosco (para revisarlo aunque la tablet abra sin red).
  static Future<String?> salidaKiosco() async {
    try {
      return await _storage.read(key: _kSalida);
    } catch (_) {
      return null;
    }
  }

  static Future<void> guardarSalidaKiosco(String? huella) async {
    if (huella == null) {
      await _storage.delete(key: _kSalida);
    } else {
      await _storage.write(key: _kSalida, value: huella);
    }
  }

  /// Llave AES-256 para cifrar en disco las plantillas descargadas.
  static Future<List<int>> llaveLocal() async {
    var s = await _storage.read(key: _kLlave);
    if (s == null) {
      final r = Random.secure();
      s = base64Encode(List<int>.generate(32, (_) => r.nextInt(256)));
      await _storage.write(key: _kLlave, value: s);
    }
    return base64Decode(s);
  }
}
