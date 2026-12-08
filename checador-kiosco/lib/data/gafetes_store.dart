import 'dart:convert';

import 'dart:io';

import 'package:cryptography/cryptography.dart';
import 'package:path/path.dart' as p;
import 'package:path_provider/path_provider.dart';

import 'secure_store.dart';

/// Dueño de un gafete vigente. La tablet guarda solo la huella (SHA-256) del código, no el código.
class GafeteLocal {
  final int empleadoId;
  final String numeroEmpleado;
  final String nombre;
  final int version;

  GafeteLocal(this.empleadoId, this.numeroEmpleado, this.nombre, this.version);
}

/// Gafetes vigentes de la sucursal, en un archivo cifrado con AES-GCM (la misma llave local que las plantillas).
/// Así un gafete se reconoce aunque no haya red. Vacío si la empresa no tiene activo el gafete.
class GafetesStore {
  GafetesStore._();
  static final GafetesStore instance = GafetesStore._();

  final _aes = AesGcm.with256bits();
  Map<String, GafeteLocal> _porHuella = {};

  bool get hayGafetes => _porHuella.isNotEmpty;

  GafeteLocal? buscar(String huella) => _porHuella[huella];

  static const prefijo = 'PRS1.';

  /// ¿Es un gafete de Presente? (cualquier otro QR se ignora).
  static bool esGafete(String? contenido) =>
      contenido != null && contenido.startsWith(prefijo) && contenido.length > prefijo.length && contenido.length <= 80;

  /// Huella del código del QR (sin el prefijo), igual a la que calcula el servidor.
  static Future<String> huella(String contenido) async {
    final h = await Sha256().hash(utf8.encode(contenido.substring(prefijo.length).trim()));
    return h.bytes.map((b) => b.toRadixString(16).padLeft(2, '0')).join();
  }

  /// Respuesta de GET /api/kiosco/gafetes.
  Future<void> reemplazar(List<dynamic> lista) async {
    _porHuella = _desde(lista);
    final llave = SecretKey(await SecureStore.llaveLocal());
    final caja = await _aes.encrypt(utf8.encode(jsonEncode(lista)), secretKey: llave);
    await (await _archivo()).writeAsString(jsonEncode({
      'nonce': caja.nonce,
      'mac': caja.mac.bytes,
      'datos': base64Encode(caja.cipherText),
    }), flush: true);
  }

  /// Al arrancar sin red: la última copia guardada.
  Future<void> cargarLocal() async {
    try {
      final a = await _archivo();
      if (!await a.exists()) return;
      final f = jsonDecode(await a.readAsString()) as Map<String, dynamic>;
      final llave = SecretKey(await SecureStore.llaveLocal());
      final plano = await _aes.decrypt(
        SecretBox(base64Decode(f['datos'] as String),
            nonce: (f['nonce'] as List).cast<int>(), mac: Mac((f['mac'] as List).cast<int>())),
        secretKey: llave,
      );
      _porHuella = _desde(jsonDecode(utf8.decode(plano)) as List<dynamic>);
    } catch (_) {
      _porHuella = {};
    }
  }

  static Future<File> _archivo() async => File(p.join((await getApplicationSupportDirectory()).path, 'gafetes.bin'));

  static Map<String, GafeteLocal> _desde(List<dynamic> lista) {
    final m = <String, GafeteLocal>{};
    for (final x in lista.whereType<Map>()) {
      final huella = x['huella'] as String?;
      if (huella == null) continue;
      m[huella] = GafeteLocal((x['empleadoId'] as num).toInt(), x['numeroEmpleado'] as String? ?? '',
          x['nombre'] as String? ?? '', (x['version'] as num?)?.toInt() ?? 1);
    }
    return m;
  }
}
