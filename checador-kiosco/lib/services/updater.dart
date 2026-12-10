import 'dart:async';
import 'dart:io';

import 'package:cryptography/cryptography.dart';
import 'package:dio/dio.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:package_info_plus/package_info_plus.dart';
import 'package:path/path.dart' as p;
import 'package:path_provider/path_provider.dart';

import '../data/api_client.dart';
import '../kiosk/modo_kiosco.dart';
import 'estado_kiosco.dart';

/// Una versión nueva ya descargada y comprobada, lista para instalarse.
class ActualizacionLista {
  final int versionCode;
  final String versionName;
  final String ruta;

  const ActualizacionLista(this.versionCode, this.versionName, this.ruta);
}

/// Autoactualización de la tablet instalada con APK (no la de Google Play ni los celulares).
///
/// 1. Revisa GET /api/kiosco/version. Si hay una versión mayor, baja el APK y comprueba su huella SHA-256
///    (sin huella no se instala nada: así nadie puede colar un APK ajeno).
/// 2. Propietaria del dispositivo (bloqueo total): se instala sola, sin preguntar, cuando nadie ha checado
///    en [inactividad]. Tarda unos segundos y la app se vuelve a abrir sola.
/// 3. Pantalla fijada: aparece un aviso y RH la instala con su PIN de salida (botón en la franja de pausa),
///    porque con la pantalla fijada Android no deja abrir el instalador.
class Updater {
  static const _canal = MethodChannel('mx.com.checador.kiosco/kiosco');

  /// Tiempo sin checadas para instalar sola (no interrumpe a quien está checando).
  static const inactividad = Duration(minutes: 15);

  /// Versión descargada esperando instalarse (la franja inferior la muestra).
  static final lista = ValueNotifier<ActualizacionLista?>(null);

  /// true mientras se copia el APK al instalador de Android.
  static final instalando = ValueNotifier<bool>(false);

  /// La app es propietaria del dispositivo (se instala sola). Sin eso, RH la instala con su PIN.
  static bool propietario = false;

  static bool _revisando = false;
  static Timer? _espera;

  static Future<void> revisar() async {
    if (_revisando || lista.value != null) return;
    _revisando = true;
    try {
      final v = await ApiClient.instance.get('/api/kiosco/version') as Map<String, dynamic>;
      final actual = int.tryParse((await PackageInfo.fromPlatform()).buildNumber) ?? 0;
      final nueva = (v['versionCode'] as num?)?.toInt() ?? 0;
      final url = v['apkUrl'] as String?;
      final huella = (v['apkSha256'] as String?)?.trim().toLowerCase();
      if (nueva <= actual || url == null || url.isEmpty || huella == null || huella.isEmpty) return;

      final carpeta = Directory(p.join((await getApplicationSupportDirectory()).path, 'actualizacion'));
      await carpeta.create(recursive: true);
      final apk = File(p.join(carpeta.path, 'presente-$nueva.apk'));
      // Se borran descargas de otras versiones (cada APK pesa ~150 MB).
      await for (final f in carpeta.list()) {
        if (f is File && f.path != apk.path) {
          try {
            await f.delete();
          } catch (_) {}
        }
      }
      if (!await apk.exists() || await _huella(apk) != huella) {
        final parcial = File('${apk.path}.parcial');
        await Dio().download(url, parcial.path,
            options: Options(receiveTimeout: const Duration(minutes: 15)));
        if (await _huella(parcial) != huella) {
          await parcial.delete();
          return;
        }
        await parcial.rename(apk.path);
      }
      lista.value = ActualizacionLista(nueva, v['versionName'] as String? ?? '$nueva', apk.path);
      propietario = await ModoKiosco.esPropietario();
      if (propietario) _instalarCuandoNoHayaNadie();
    } catch (_) {
      // Sin red o sin versión publicada: se vuelve a intentar en la siguiente revisión.
    } finally {
      _revisando = false;
    }
  }

  /// Bloqueo total: espera a que nadie haya checado en [inactividad] y se instala sola.
  static void _instalarCuandoNoHayaNadie() {
    _espera?.cancel();
    _espera = Timer.periodic(const Duration(minutes: 1), (t) async {
      final ultima = EstadoKiosco.instance.ultimaChecada;
      if (ultima == null || DateTime.now().difference(ultima) >= inactividad) {
        t.cancel();
        // Si Android la rechaza, se vuelve a intentar en la siguiente revisión.
        if (!await instalar()) lista.value = null;
      }
    });
  }

  /// Entrega el APK al instalador de Android. Con bloqueo total no pregunta; si no, Android pide confirmar
  /// (por eso, sin bloqueo total, solo se llama desde la pausa del kiosco con el PIN de RH).
  static Future<bool> instalar() async {
    final a = lista.value;
    if (a == null || instalando.value) return false;
    instalando.value = true;
    try {
      await _canal.invokeMethod('instalar', {'ruta': a.ruta});
      return true;
    } catch (_) {
      return false;
    } finally {
      // Si se instaló, Android cierra la app; si no, se puede volver a intentar.
      instalando.value = false;
    }
  }

  /// SHA-256 del archivo en hexadecimal, leyéndolo por partes (no carga 150 MB en memoria).
  static Future<String> _huella(File f) async {
    final sink = Sha256().newHashSink();
    await for (final parte in f.openRead()) {
      sink.add(parte);
    }
    sink.close();
    final bytes = (await sink.hash()).bytes;
    return bytes.map((b) => b.toRadixString(16).padLeft(2, '0')).join();
  }
}
