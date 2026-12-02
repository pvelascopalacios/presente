import 'dart:convert';
import 'dart:math';

import 'package:flutter_secure_storage/flutter_secure_storage.dart';

/// Token de la tablet y llave local de cifrado, en el almacén seguro de Android (Keystore).
class SecureStore {
  static const _storage = FlutterSecureStorage(aOptions: AndroidOptions(encryptedSharedPreferences: true));
  static const _kToken = 'dispositivo_token';
  static const _kLlave = 'llave_local';
  static const _kInfo = 'dispositivo_info';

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
