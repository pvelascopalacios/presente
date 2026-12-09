import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:geocoding/geocoding.dart';
import 'package:geolocator/geolocator.dart';

import '../config.dart';

/// Por qué no hay ubicación (la pantalla dice qué hacer en cada caso).
enum ProblemaUbicacion { ninguno, gpsApagado, permisoNegado, permisoBloqueado, sinSenal }

/// Lo que se muestra en la tarjeta de ubicación del modo personal.
class EstadoUbicacion {
  final double? latitud;
  final double? longitud;
  final double? precisionM;
  final String? direccion;
  final DateTime? tomadaEn;
  /// Android avisa si la ubicación viene de una app que la inventa (opciones de desarrollador).
  /// En iPhone siempre es false: no hay forma confiable de saberlo.
  final bool simulada;
  final ProblemaUbicacion problema;
  final bool buscando;

  const EstadoUbicacion({
    this.latitud,
    this.longitud,
    this.precisionM,
    this.direccion,
    this.tomadaEn,
    this.simulada = false,
    this.problema = ProblemaUbicacion.ninguno,
    this.buscando = false,
  });

  bool get tiene => latitud != null && longitud != null;

  EstadoUbicacion buscandoAhora() => EstadoUbicacion(
      latitud: latitud,
      longitud: longitud,
      precisionM: precisionM,
      direccion: direccion,
      tomadaEn: tomadaEn,
      simulada: simulada,
      buscando: true);
}

/// Ubicación del celular **solo al momento de checar** (modo personal). Nunca corre en segundo plano
/// ni rastrea al empleado: se pide al abrir la pantalla de checar y al tocar el botón.
class UbicacionService {
  UbicacionService._();
  static final UbicacionService instance = UbicacionService._();

  final estado = ValueNotifier<EstadoUbicacion>(const EstadoUbicacion());

  /// Aviso que se muestra justo antes de la ventana de Android que pide el permiso (lo exige Google
  /// Play). Devuelve true si la persona decide continuar. Lo pone la pantalla del celular.
  Future<bool> Function()? avisoPrevio;
  Future<EstadoUbicacion>? _enCurso;

  /// Pide permiso (solo "mientras se usa la app") y toma la ubicación actual.
  Future<EstadoUbicacion> actualizar() => _enCurso ??= _tomar().whenComplete(() => _enCurso = null);

  /// Para la checada: la última si es reciente; si no, una nueva. Null si no se pudo (la checada se
  /// registra igual y RH la ve como "sin ubicación").
  Future<Map<String, dynamic>?> paraChecada() async {
    var e = estado.value;
    final vieja = e.tomadaEn == null || DateTime.now().difference(e.tomadaEn!) > Config.ubicacionVigente;
    if (!e.tiene || vieja) {
      e = await actualizar();
    }
    if (!e.tiene) return null;
    return {
      'latitud': double.parse(e.latitud!.toStringAsFixed(6)),
      'longitud': double.parse(e.longitud!.toStringAsFixed(6)),
      if (e.precisionM != null) 'precisionM': double.parse(e.precisionM!.toStringAsFixed(1)),
      'tsUbicacion': e.tomadaEn!.toUtc().toIso8601String(),
      if (e.direccion != null) 'direccion': e.direccion,
      // RH lo revisa; el empleado no ve ningún aviso.
      'simulada': e.simulada,
    };
  }

  Future<EstadoUbicacion> _tomar() async {
    estado.value = estado.value.buscandoAhora();
    final problema = await _permiso();
    if (problema != ProblemaUbicacion.ninguno) {
      return estado.value = EstadoUbicacion(problema: problema);
    }
    Position? p;
    try {
      p = await Geolocator.getCurrentPosition(
        locationSettings: const LocationSettings(accuracy: LocationAccuracy.high, timeLimit: Duration(seconds: 12)),
      );
    } catch (_) {
      // Sin señal de GPS a tiempo: sirve la última conocida si es de hace poco.
      try {
        final ultima = await Geolocator.getLastKnownPosition();
        if (ultima != null && DateTime.now().difference(ultima.timestamp) < const Duration(minutes: 10)) {
          p = ultima;
        }
      } catch (_) {}
    }
    if (p == null) {
      return estado.value = const EstadoUbicacion(problema: ProblemaUbicacion.sinSenal);
    }
    final base = EstadoUbicacion(
      latitud: p.latitude,
      longitud: p.longitude,
      precisionM: p.accuracy,
      tomadaEn: p.timestamp,
      simulada: p.isMocked,
    );
    estado.value = base;
    // La dirección la da el propio celular (requiere datos); si no hay, se queda en coordenadas.
    final direccion = await _direccion(p.latitude, p.longitude);
    return estado.value = EstadoUbicacion(
      latitud: base.latitud,
      longitud: base.longitud,
      precisionM: base.precisionM,
      tomadaEn: base.tomadaEn,
      simulada: base.simulada,
      direccion: direccion,
    );
  }

  Future<ProblemaUbicacion> _permiso() async {
    try {
      if (!await Geolocator.isLocationServiceEnabled()) return ProblemaUbicacion.gpsApagado;
      var permiso = await Geolocator.checkPermission();
      if (permiso == LocationPermission.denied) {
        // Primero se explica para qué es; si la persona dice "Ahora no", no se pide.
        final aviso = avisoPrevio;
        if (aviso != null && !await aviso()) return ProblemaUbicacion.permisoNegado;
        permiso = await Geolocator.requestPermission();
      }
      if (permiso == LocationPermission.deniedForever) return ProblemaUbicacion.permisoBloqueado;
      if (permiso == LocationPermission.denied) return ProblemaUbicacion.permisoNegado;
      return ProblemaUbicacion.ninguno;
    } catch (_) {
      return ProblemaUbicacion.permisoNegado;
    }
  }

  Future<String?> _direccion(double lat, double lon) async {
    try {
      await setLocaleIdentifier('es_MX');
      final lugares = await placemarkFromCoordinates(lat, lon).timeout(const Duration(seconds: 5));
      if (lugares.isEmpty) return null;
      final l = lugares.first;
      final calle = [l.thoroughfare, l.subThoroughfare].where((x) => x != null && x.isNotEmpty).join(' ');
      final partes = <String>[
        if (calle.isNotEmpty) calle else if ((l.name ?? '').isNotEmpty) l.name!,
        if ((l.locality ?? '').isNotEmpty) l.locality! else if ((l.subAdministrativeArea ?? '').isNotEmpty) l.subAdministrativeArea!,
        if ((l.administrativeArea ?? '').isNotEmpty) l.administrativeArea!,
      ];
      final texto = partes.toSet().join(', ');
      if (texto.isEmpty) return null;
      return texto.length > 300 ? texto.substring(0, 300) : texto;
    } catch (_) {
      return null;
    }
  }

  /// Abre los ajustes para encender el GPS o dar el permiso.
  Future<void> abrirAjustes(ProblemaUbicacion p) async {
    if (p == ProblemaUbicacion.gpsApagado) {
      await Geolocator.openLocationSettings();
    } else if (p == ProblemaUbicacion.permisoNegado) {
      // Aún se puede pedir dentro de la app (con su aviso previo); solo si lo bloqueó se va a Ajustes.
      await actualizar();
    } else {
      await Geolocator.openAppSettings();
    }
  }
}
