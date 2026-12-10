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

  /// [pruebaVida]: gesto que pasó (PARPADEO, GIRO, SONRISA), o null si no se pidió.
  Future<ResultadoChecada> conRostro(Coincidencia c, Analisis a, {String? pruebaVida}) {
    final datos = <String, dynamic>{
      if (pruebaVida != null) 'pruebaVida': pruebaVida,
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

  static const rutaGafete = '/api/kiosco/checadas/gafete';

  /// Checada mostrando el gafete. [similitud]: parecido de la cara de la foto con el dueño (null si no se vio
  /// una cara o no tiene rostro registrado). Sin red se guarda en la cola como las demás.
  Future<ResultadoChecada> conGafete(String qr, String nombre, File foto, {double? similitud}) {
    return _enviar(rutaGafete, {
      'qr': qr,
      if (similitud != null) 'similitud': double.parse(similitud.toStringAsFixed(4)),
    }, foto, nombre);
  }

  /// [trasPruebaVida]: checa con PIN porque no pasó la prueba de vida con su rostro (queda por revisar).
  Future<ResultadoChecada> conPin(String numero, String pin, String nombre, File foto, {bool trasPruebaVida = false}) {
    return _enviar(rutaPin, {'numeroEmpleado': numero, 'pin': pin, if (trasPruebaVida) 'trasPruebaVida': true}, foto, nombre);
  }

  static const rutaIntentoVida = '/api/kiosco/intentos-vida';

  /// Avisa al servidor de un intento que no pasó la prueba de vida (posible foto o video), con la foto.
  /// No es checada: RH lo ve en "No se registraron". Sin red se guarda en la cola y se manda después.
  Future<void> intentoVida(Coincidencia c, Analisis a, String reto, String motivo) async {
    final datos = <String, dynamic>{
      'empleadoId': c.empleado.empleadoId,
      'similitud': double.parse(c.similitud.toStringAsFixed(4)),
      'reto': reto,
      'motivo': motivo,
      'offlineUuid': _uuid.v4(),
      'tsDispositivo': DateTime.now().toUtc().toIso8601String(),
    };
    try {
      await ApiClient.instance.postChecada(rutaIntentoVida, datos, a.evidencia);
    } on ApiError catch (e) {
      if (!e.sinConexion && e.status != 503) return; // otro error: no vale la pena reintentar
      await ColaDb.instance.encolar(rutaIntentoVida, datos, a.evidencia);
      EstadoKiosco.instance.cola(await ColaDb.instance.cuantas());
    } catch (_) {
      // Nunca debe estorbar a la persona que está checando.
    }
  }

  static const rutaIntentoZona = '/api/kiosco/intentos-zona';

  /// El celular no dejó checar por estar fuera de la zona: RH lo ve en "No se registraron".
  /// Solo si hay red (no hay foto que encolar); nunca estorba a quien intenta checar.
  Future<void> intentoZona(EstadoUbicacion u) async {
    if (!u.tiene) return;
    final e = EstadoKiosco.instance;
    try {
      await ApiClient.instance.post(rutaIntentoZona, {
        'offlineUuid': _uuid.v4(),
        if (e.personal && e.empleadoId != null) 'empleadoId': e.empleadoId,
        'tsDispositivo': DateTime.now().toUtc().toIso8601String(),
        'ubicacion': {
          'latitud': double.parse(u.latitud!.toStringAsFixed(6)),
          'longitud': double.parse(u.longitud!.toStringAsFixed(6)),
          if (u.precisionM != null) 'precisionM': double.parse(u.precisionM!.toStringAsFixed(1)),
          if (u.tomadaEn != null) 'tsUbicacion': u.tomadaEn!.toUtc().toIso8601String(),
          if (u.direccion != null) 'direccion': u.direccion,
          'simulada': u.simulada,
        },
      });
    } catch (_) {}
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
      final p = data['puntualidad'] as String?;
      final comida = p == 'COMIDA_SALIDA' ? 'Salida a comer'
          : p == 'COMIDA_REGRESO' || p == 'COMIDA_TARDE' ? 'Regreso de comida'
          : null;
      final mensaje = data['duplicada'] == true
          ? 'Tu ${comida?.toLowerCase() ?? (tipo == 'ENTRADA' ? 'entrada' : 'salida')} ya estaba registrada'
          : comida != null ? '$comida registrada'
          : '${tipo == 'ENTRADA' ? 'Entrada' : 'Salida'} registrada';
      EstadoKiosco.instance.agregarReciente(ChecadaReciente(
          data['empleado'] as String? ?? nombre, tipo, data['horaLocal'] as String, _estado(data),
          folio: data['folio'] as String?, revisar: p == 'SALIDA_SIN_ENTRADA' || p == 'SALIDA_REPETIDA'));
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
      case 'COMIDA_SALIDA':
        return 'Salió a comer';
      case 'COMIDA_REGRESO':
        return 'Regresó de comer';
      case 'COMIDA_TARDE':
        return 'Comida +${duracion((d['minutos'] as num?)?.toInt() ?? 0)}';
      case 'SALIDA_SIN_ENTRADA':
        return 'Sin entrada';
      case 'SALIDA_REPETIDA':
        return 'Salida repetida';
      default:
        return d['requiereRevision'] == true ? 'Por revisar' : 'Registrada';
    }
  }
}
