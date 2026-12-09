import 'dart:async';
import 'dart:convert';

import 'package:cryptography/cryptography.dart';
import 'package:flutter/widgets.dart';

import '../data/secure_store.dart';
import '../kiosk/modo_kiosco.dart';
import 'estado_kiosco.dart';

/// Salida temporal del modo kiosco en la tablet. RH mantiene presionado el logo, escribe el PIN de la
/// empresa y la app se puede ocultar unos minutos; después se vuelve a fijar sola.
/// El PIN se revisa en la tablet (sin internet) contra la huella PBKDF2 que manda el servidor.
class SalidaKiosco with WidgetsBindingObserver {
  SalidaKiosco._();

  static final SalidaKiosco instance = SalidaKiosco._();

  static const duracionPausa = Duration(minutes: 10);
  static const maxIntentos = 5;
  static const bloqueo = Duration(minutes: 5);

  /// "pbkdf2-sha256$iteraciones$sal$huella" o null si la empresa no configuró PIN.
  String? _huella;

  /// Hasta cuándo la app no está fija; null = fija (o celular).
  DateTime? _pausaHasta;

  /// Tiempo que falta para volver a fijar (la franja lo muestra); null = no está en pausa.
  final restante = ValueNotifier<Duration?>(null);

  int _fallidos = 0;
  DateTime? _bloqueadaHasta;
  Timer? _reloj;
  bool _observando = false;

  /// Hay PIN configurado y es una tablet (los celulares nunca se fijan).
  bool get disponible => _huella != null && !EstadoKiosco.instance.movil;

  bool get enPausa => _pausaHasta != null;

  /// Si hubo demasiados intentos fallidos, hasta cuándo hay que esperar.
  DateTime? get bloqueadaHasta {
    final b = _bloqueadaHasta;
    if (b != null && DateTime.now().isAfter(b)) {
      _bloqueadaHasta = null;
      _fallidos = 0;
      return null;
    }
    return b;
  }

  /// Al arrancar: la huella guardada (para revisar el PIN aunque la tablet abra sin red).
  Future<void> cargar() async {
    _huella = await SecureStore.salidaKiosco();
    if (!_observando) {
      WidgetsBinding.instance.addObserver(this);
      _observando = true;
    }
  }

  /// Lo que manda el servidor en la configuración (null = la empresa quitó el PIN).
  Future<void> actualizar(String? huella) async {
    final h = (huella == null || huella.isEmpty) ? null : huella;
    if (h == _huella) return;
    _huella = h;
    await SecureStore.guardarSalidaKiosco(h);
  }

  /// Revisa el PIN. Tras 5 intentos fallidos se bloquea 5 minutos.
  Future<bool> verificar(String pin) async {
    if (bloqueadaHasta != null) return false;
    final ok = await _coincide(pin);
    if (ok) {
      _fallidos = 0;
    } else if (++_fallidos >= maxIntentos) {
      _bloqueadaHasta = DateTime.now().add(bloqueo);
    }
    return ok;
  }

  Future<bool> _coincide(String pin) async {
    final partes = (_huella ?? '').split(r'$');
    if (partes.length != 4 || partes[0] != 'pbkdf2-sha256') return false;
    try {
      final iteraciones = int.parse(partes[1]);
      final sal = base64Decode(partes[2]);
      final esperada = base64Decode(partes[3]);
      final pbkdf2 = Pbkdf2(macAlgorithm: Hmac.sha256(), iterations: iteraciones, bits: esperada.length * 8);
      final llave = await pbkdf2.deriveKeyFromPassword(password: pin, nonce: sal);
      final calculada = await llave.extractBytes();
      if (calculada.length != esperada.length) return false;
      var dif = 0;
      for (var i = 0; i < esperada.length; i++) {
        dif |= calculada[i] ^ esperada[i];
      }
      return dif == 0;
    } catch (_) {
      return false;
    }
  }

  /// Quita la fijación por [duracionPausa]; luego se vuelve a fijar sola.
  Future<void> pausar() async {
    await ModoKiosco.desactivar();
    _pausaHasta = DateTime.now().add(duracionPausa);
    restante.value = duracionPausa;
    _reloj?.cancel();
    _reloj = Timer.periodic(const Duration(seconds: 1), (_) => _revisar());
  }

  /// Vuelve a fijar la app ya (botón "Fijar ahora" o al terminar la pausa).
  Future<void> fijarAhora() async {
    _reloj?.cancel();
    _reloj = null;
    _pausaHasta = null;
    restante.value = null;
    if (!EstadoKiosco.instance.movil) await ModoKiosco.activar();
  }

  /// Cada segundo: avisa a la franja (cuenta regresiva) y, al terminar, vuelve a fijar.
  void _revisar() {
    final hasta = _pausaHasta;
    if (hasta == null) return;
    final falta = hasta.difference(DateTime.now());
    if (falta.isNegative) {
      restante.value = Duration.zero;
      // Android solo deja fijar si la app está en pantalla; si no, se hace al volver (didChangeAppLifecycleState).
      if (WidgetsBinding.instance.lifecycleState == AppLifecycleState.resumed) fijarAhora();
    } else {
      restante.value = falta;
    }
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state != AppLifecycleState.resumed) return;
    final hasta = _pausaHasta;
    if (hasta != null && DateTime.now().isAfter(hasta)) fijarAhora();
  }

  /// Al desvincular el equipo: se olvida el PIN y la pausa.
  Future<void> olvidar() async {
    _reloj?.cancel();
    _reloj = null;
    _pausaHasta = null;
    restante.value = null;
    _huella = null;
    _fallidos = 0;
    _bloqueadaHasta = null;
    await SecureStore.guardarSalidaKiosco(null);
  }
}
