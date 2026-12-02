import 'dart:convert';
import 'dart:io';

import 'package:uuid/uuid.dart';

import '../data/api_client.dart';
import '../data/cola_db.dart';
import '../face/face_analyzer.dart';
import '../face/face_embedder.dart';
import '../face/matcher.dart';
import '../config.dart';
import 'estado_kiosco.dart';
import 'hora_sucursal.dart';
import 'ubicacion_service.dart';

/// Resultado que se muestra en la pantalla de éxito.
class ResultadoChecada {
  final bool guardadaSinConexion;
  final Map<String, dynamic>? data; // ChecadaResultadoDto del backend
  final String mensaje;
  final String nombre;

  ResultadoChecada({required this.guardadaSinConexion, required this.data, required this.mensaje, required this.nombre});

  String get tipo => data?['tipo'] as String? ?? 'PENDIENTE';
  bool get acuerdoPendiente => data?['acuerdoPendiente'] == true;

  /// Correcciones de su hora que aún no ha visto (servidor V12+; vacío con un servidor anterior o sin red).
  List<Map<String, dynamic>> get correcciones =>
      ((data?['correcciones'] as List?) ?? const []).whereType<Map>().map((m) => Map<String, dynamic>.from(m)).toList();

  int? get empleadoId => (data?['empleadoId'] as num?)?.toInt();
}

class ChecadaService {
  ChecadaService._();
  static final ChecadaService instance = ChecadaService._();

  static const rutaPin = '/api/kiosco/checadas';
  static const rutaRostro = '/api/kiosco/checadas/rostro';
  final _uuid = const Uuid();

  Future<ResultadoChecada> conRostro(Coincidencia c, Analisis a) {
    final datos = <String, dynamic>{
      'empleadoId': c.empleado.empleadoId,
      'similitud': double.parse(c.similitud.toStringAsFixed(4)),
      if (a.suplantacion != null) 'suplantacion': double.parse(a.suplantacion!.toStringAsFixed(4)),
      'modelo': Config.modelo,
      'calidad': double.parse(a.calidad.clamp(0.0, 1.0).toStringAsFixed(3)),
      // Con coincidencia alta, el servidor guarda este vector como plantilla nueva (se adapta con el uso).
      if (c.similitud >= EstadoKiosco.instance.umbralCoincidencia)
        'plantilla': base64Encode(FaceEmbedder.aBytes(a.vector)),
    };
    return _enviar(rutaRostro, datos, a.evidencia, c.empleado.nombre);
  }

  Future<ResultadoChecada> conPin(String numero, String pin, String nombre, File foto) {
    return _enviar(rutaPin, {'numeroEmpleado': numero, 'pin': pin}, foto, nombre);
  }

  Future<ResultadoChecada> _enviar(String ruta, Map<String, dynamic> base, File foto, String nombre) async {
    final datos = <String, dynamic>{
      ...base,
      'offlineUuid': _uuid.v4(),
      'tsDispositivo': DateTime.now().toUtc().toIso8601String(),
      'sinConexion': false,
    };
    // Celular (personal o de cuadrilla): dónde se checó, solo en este momento. Si no se pudo, va igual.
    if (EstadoKiosco.instance.movil) {
      // Con tope de tiempo: sin GPS la checada no se queda esperando.
      final u = await UbicacionService.instance
          .paraChecada()
          .timeout(const Duration(seconds: 15), onTimeout: () => null);
      if (u != null) datos['ubicacion'] = u;
    }
    try {
      final data = await ApiClient.instance.postChecada(ruta, datos, foto) as Map<String, dynamic>;
      EstadoKiosco.instance.conexion(true);
      final tipo = data['tipo'] as String;
      final mensaje = data['duplicada'] == true
          ? 'Tu ${tipo == 'ENTRADA' ? 'entrada' : 'salida'} ya estaba registrada'
          : '${tipo == 'ENTRADA' ? 'Entrada' : 'Salida'} registrada';
      EstadoKiosco.instance.agregarReciente(
          ChecadaReciente(data['empleado'] as String? ?? nombre, tipo, data['horaLocal'] as String, _estado(data)));
      return ResultadoChecada(guardadaSinConexion: false, data: data, mensaje: mensaje, nombre: data['empleado'] as String? ?? nombre);
    } on ApiError catch (e) {
      if (!e.sinConexion && e.status != 503) rethrow;
      // Sin red (o S3 caído): se guarda con la hora de la tablet y se envía después.
      datos['sinConexion'] = true;
      await ColaDb.instance.encolar(ruta, datos, foto);
      EstadoKiosco.instance.conexion(false);
      EstadoKiosco.instance.cola(await ColaDb.instance.cuantas());
      final hora = HoraSucursal.hhmm();
      EstadoKiosco.instance.agregarReciente(ChecadaReciente(nombre, 'PENDIENTE', hora, 'Por enviar'));
      return ResultadoChecada(guardadaSinConexion: true, data: null,
          mensaje: 'Checada guardada a las $hora. Se enviará al volver la conexión.', nombre: nombre);
    }
  }

  static String _estado(Map<String, dynamic> d) {
    switch (d['puntualidad']) {
      case 'RETARDO':
        return 'Retardo ${duracion((d['minutos'] as num?)?.toInt() ?? 0)}';
      case 'SALIDA_ANTICIPADA':
        final m = (d['minutos'] as num?)?.toInt() ?? 0;
        return m > 0 ? 'Salida anticipada ${duracion(m)}' : 'Salida anticipada';
      case 'A_TIEMPO':
        return 'A tiempo';
      default:
        return d['requiereRevision'] == true ? 'Por revisar' : 'Registrada';
    }
  }
}
