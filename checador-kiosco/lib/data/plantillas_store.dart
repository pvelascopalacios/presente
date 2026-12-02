import 'dart:convert';
import 'dart:typed_data';

import 'package:cryptography/cryptography.dart';
import 'package:sqflite/sqflite.dart';

import 'cola_db.dart';
import 'secure_store.dart';

/// Plantilla de un empleado: varios vectores normalizados (uno por foto del alta).
class PlantillaEmpleado {
  final int empleadoId;
  final String numeroEmpleado;
  final String nombre;
  final List<Float32List> vectores;

  PlantillaEmpleado(this.empleadoId, this.numeroEmpleado, this.nombre, this.vectores);
}

/// Copia local de las plantillas de la sucursal, cifrada con AES-GCM en SQLite.
/// En memoria quedan descifradas para comparar rápido.
class PlantillasStore {
  PlantillasStore._();
  static final PlantillasStore instance = PlantillasStore._();

  final _aes = AesGcm.with256bits();
  List<PlantillaEmpleado> _plantillas = [];
  DateTime? actualizadas;

  List<PlantillaEmpleado> get todas => _plantillas;

  /// Respuesta de GET /api/kiosco/plantillas.
  Future<void> reemplazar(Map<String, dynamic> dto) async {
    _plantillas = _desdeDto(dto);
    actualizadas = DateTime.now();
    final llave = SecretKey(await SecureStore.llaveLocal());
    final caja = await _aes.encrypt(utf8.encode(jsonEncode(dto)), secretKey: llave);
    final db = await ColaDb.instance.db;
    await db.insert('plantillas', {
      'id': 1,
      'nonce': Uint8List.fromList(caja.nonce),
      'datos': Uint8List.fromList(caja.cipherText),
      'mac': Uint8List.fromList(caja.mac.bytes),
    },
        conflictAlgorithm: ConflictAlgorithm.replace);
  }

  /// Al arrancar sin red: carga la última copia guardada.
  Future<void> cargarLocal() async {
    final db = await ColaDb.instance.db;
    final filas = await db.query('plantillas', where: 'id = 1');
    if (filas.isEmpty) return;
    final f = filas.first;
    final llave = SecretKey(await SecureStore.llaveLocal());
    try {
      final plano = await _aes.decrypt(
        SecretBox(f['datos'] as List<int>, nonce: f['nonce'] as List<int>, mac: Mac(f['mac'] as List<int>)),
        secretKey: llave,
      );
      _plantillas = _desdeDto(jsonDecode(utf8.decode(plano)) as Map<String, dynamic>);
    } catch (_) {
      _plantillas = [];
    }
  }

  static List<PlantillaEmpleado> _desdeDto(Map<String, dynamic> dto) {
    final lista = (dto['empleados'] as List? ?? []).cast<Map<String, dynamic>>();
    return lista.map((e) {
      final vectores = (e['embeddings'] as List).map((b64) {
        final bytes = base64Decode(b64 as String);
        return Float32List.view(Uint8List.fromList(bytes).buffer); // float32 little-endian
      }).toList();
      return PlantillaEmpleado(e['empleadoId'] as int, e['numeroEmpleado'] as String, e['nombre'] as String, vectores);
    }).toList();
  }
}
