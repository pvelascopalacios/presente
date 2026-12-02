import 'dart:convert';
import 'dart:io';

import 'package:path/path.dart' as p;
import 'package:path_provider/path_provider.dart';
import 'package:sqflite/sqflite.dart';

/// Checada capturada sin conexión, pendiente de enviar.
class ChecadaPendiente {
  final int id;
  final String ruta; // /api/kiosco/checadas o /api/kiosco/checadas/rostro
  final Map<String, dynamic> datos;
  final String fotoPath;
  final int intentos;

  ChecadaPendiente(this.id, this.ruta, this.datos, this.fotoPath, this.intentos);
}

/// Cola local en SQLite. Cada checada lleva su offlineUuid: reenviarla no la duplica en el servidor.
class ColaDb {
  ColaDb._();
  static final ColaDb instance = ColaDb._();
  Database? _db;

  Future<Database> _abrir() async {
    if (_db != null) return _db!;
    final dir = await getApplicationDocumentsDirectory();
    _db = await openDatabase(p.join(dir.path, 'checador.db'), version: 1, onCreate: (db, v) async {
      await db.execute('''
        CREATE TABLE cola (
          id INTEGER PRIMARY KEY AUTOINCREMENT,
          ruta TEXT NOT NULL,
          datos TEXT NOT NULL,
          foto_path TEXT NOT NULL,
          intentos INTEGER NOT NULL DEFAULT 0,
          creado_en TEXT NOT NULL
        )''');
      await db.execute('''
        CREATE TABLE plantillas (
          id INTEGER PRIMARY KEY CHECK (id = 1),
          nonce BLOB NOT NULL,
          datos BLOB NOT NULL,
          mac BLOB NOT NULL
        )''');
    });
    return _db!;
  }

  Future<Database> get db => _abrir();

  /// Copia la foto a la carpeta de la app para que sobreviva hasta que se envíe.
  Future<void> encolar(String ruta, Map<String, dynamic> datos, File foto) async {
    final dir = Directory(p.join((await getApplicationDocumentsDirectory()).path, 'cola'));
    await dir.create(recursive: true);
    final destino = p.join(dir.path, '${datos['offlineUuid']}.jpg');
    await foto.copy(destino);
    await (await db).insert('cola', {
      'ruta': ruta,
      'datos': jsonEncode(datos),
      'foto_path': destino,
      'creado_en': DateTime.now().toIso8601String(),
    });
  }

  Future<List<ChecadaPendiente>> pendientes({int limite = 20}) async {
    final filas = await (await db).query('cola', orderBy: 'id', limit: limite);
    return filas
        .map((f) => ChecadaPendiente(f['id'] as int, f['ruta'] as String,
            jsonDecode(f['datos'] as String) as Map<String, dynamic>, f['foto_path'] as String, f['intentos'] as int))
        .toList();
  }

  Future<int> cuantas() async =>
      Sqflite.firstIntValue(await (await db).rawQuery('SELECT count(*) FROM cola')) ?? 0;

  Future<void> quitar(ChecadaPendiente c) async {
    await (await db).delete('cola', where: 'id = ?', whereArgs: [c.id]);
    final f = File(c.fotoPath);
    if (await f.exists()) await f.delete();
  }

  Future<void> sumarIntento(ChecadaPendiente c) async {
    await (await db).rawUpdate('UPDATE cola SET intentos = intentos + 1 WHERE id = ?', [c.id]);
  }
}
