import 'dart:async';
import 'dart:io';

import 'package:battery_plus/battery_plus.dart';
import 'package:connectivity_plus/connectivity_plus.dart';
import 'package:package_info_plus/package_info_plus.dart';

import '../data/api_client.dart';
import '../data/cola_db.dart';
import '../data/gafetes_store.dart';
import '../data/plantillas_store.dart';
import '../config.dart';
import 'estado_kiosco.dart';
import 'salida_kiosco.dart';
import 'updater.dart';

/// Tareas de fondo: configuración, plantillas, envío de la cola, reporte de estado y actualizaciones.
class SyncService {
  SyncService._();
  static final SyncService instance = SyncService._();

  Timer? _heartbeat;
  Timer? _plantillas;
  Timer? _actualizacion;
  StreamSubscription? _red;
  bool _enviando = false;

  Future<void> iniciar() async {
    final info = await PackageInfo.fromPlatform();
    EstadoKiosco.instance.versionApp = info.version;
    await PlantillasStore.instance.cargarLocal();
    await GafetesStore.instance.cargarLocal();
    EstadoKiosco.instance.cola(await ColaDb.instance.cuantas());

    await _configuracion();
    await refrescarPlantillas();
    await enviarCola();
    await _reportar();

    final e = EstadoKiosco.instance;
    // En los celulares se reporta y se bajan rostros con menos frecuencia (batería y datos).
    final heartbeat = e.movil ? Config.personalHeartbeatSegundos : e.heartbeatSegundos;
    final plantillas = e.movil ? Config.personalPlantillasSegundos : e.plantillasSegundos;
    _heartbeat = Timer.periodic(Duration(seconds: heartbeat), (_) async {
      await _reportar();
      await enviarCola();
    });
    _plantillas = Timer.periodic(Duration(seconds: plantillas), (_) => refrescarPlantillas());
    _red = Connectivity().onConnectivityChanged.listen((r) {
      if (!r.contains(ConnectivityResult.none)) enviarCola();
    });
    // Se actualiza sola solo la tablet instalada con APK; en tienda y en celulares, por la tienda.
    if (!Config.tienda && !e.movil) {
      _actualizacion = Timer.periodic(const Duration(hours: 6), (_) => Updater.revisar());
      Updater.revisar();
    }
  }

  void detener() {
    _heartbeat?.cancel();
    _plantillas?.cancel();
    _actualizacion?.cancel();
    _red?.cancel();
  }

  /// Al volver a la app (celular): configuración y cola al día.
  Future<void> alReanudar() async {
    await _configuracion();
    await enviarCola();
    // Cuadrilla: rostros nuevos de la sucursal (alguien que se registró hoy).
    if (EstadoKiosco.instance.cuadrilla) await refrescarPlantillas();
  }

  Future<void> _configuracion() async {
    try {
      final c = await ApiClient.instance.get('/api/kiosco/configuracion') as Map<String, dynamic>;
      EstadoKiosco.instance.aplicarConfiguracion(c);
      // Servidores anteriores no mandan el PIN de salida: se conserva el que había.
      if (c.containsKey('salidaKiosco')) await SalidaKiosco.instance.actualizar(c['salidaKiosco'] as String?);
      EstadoKiosco.instance.conexion(true);
    } on ApiError catch (e) {
      EstadoKiosco.instance.conexion(!e.sinConexion);
      // Celular que RH desvinculó, desactivó o al que le quitó el permiso: el servidor ya no lo reconoce.
      if (EstadoKiosco.instance.movil && (e.status == 401 || e.status == 403)) {
        EstadoKiosco.instance.marcarDesvinculado();
      }
    }
  }

  Future<void> refrescarPlantillas() async {
    try {
      final dto = await ApiClient.instance.get('/api/kiosco/plantillas') as Map<String, dynamic>;
      await PlantillasStore.instance.reemplazar(dto);
      EstadoKiosco.instance.conexion(true);
    } on ApiError catch (e) {
      if (e.sinConexion) EstadoKiosco.instance.conexion(false);
    }
    await refrescarGafetes();
  }

  /// Gafetes vigentes de la sucursal (vacío si la empresa no los usa). Se bajan junto con los rostros.
  Future<void> refrescarGafetes() async {
    if (EstadoKiosco.instance.personal) return;
    try {
      final lista = await ApiClient.instance.get('/api/kiosco/gafetes') as List<dynamic>;
      await GafetesStore.instance.reemplazar(lista);
    } on ApiError catch (e) {
      // 404: servidor anterior sin gafetes. Se conserva lo que haya.
      if (e.sinConexion) EstadoKiosco.instance.conexion(false);
    } catch (_) {}
  }

  Future<void> _reportar() async {
    int? bateria;
    try {
      bateria = await Battery().batteryLevel;
    } catch (_) {}
    try {
      await ApiClient.instance.post('/api/kiosco/heartbeat', {
        'versionApp': EstadoKiosco.instance.versionApp,
        if (bateria != null) 'bateria': bateria,
        'pendientesCola': await ColaDb.instance.cuantas(),
      });
      EstadoKiosco.instance.conexion(true);
    } on ApiError catch (e) {
      EstadoKiosco.instance.conexion(!e.sinConexion);
    }
  }

  /// Envía la cola en orden. Se queda en la cola lo que falla por red o por error temporal del servidor;
  /// lo que el servidor rechaza por una regla (PIN incorrecto, más de 30 días…) se descarta.
  Future<void> enviarCola() async {
    if (_enviando) return;
    _enviando = true;
    try {
      for (final c in await ColaDb.instance.pendientes()) {
        try {
          await ApiClient.instance.postChecada(c.ruta, c.datos, File(c.fotoPath));
          await ColaDb.instance.quitar(c);
          EstadoKiosco.instance.conexion(true);
        } on ApiError catch (e) {
          if (e.sinConexion) {
            EstadoKiosco.instance.conexion(false);
            break;
          }
          final status = e.status ?? 0;
          if (status == 401 || status == 503 || status >= 500) {
            await ColaDb.instance.sumarIntento(c);
            break;
          }
          await ColaDb.instance.quitar(c); // regla de negocio: no tiene caso reintentar
        }
      }
    } finally {
      EstadoKiosco.instance.cola(await ColaDb.instance.cuantas());
      _enviando = false;
    }
  }
}
