import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:wakelock_plus/wakelock_plus.dart';

import 'data/secure_store.dart';
import 'face/anti_spoof.dart';
import 'face/face_embedder.dart';
import 'kiosk/modo_kiosco.dart';
import 'services/salida_kiosco.dart';
import 'services/estado_kiosco.dart';
import 'services/sync_service.dart';
import 'ui/home_screen.dart';
import 'ui/navegacion.dart';
import 'ui/personal/personal_home_screen.dart';
import 'ui/tema.dart';
import 'ui/vincular_screen.dart';

class ChecadorApp extends StatelessWidget {
  const ChecadorApp({super.key});

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'Presente',
      navigatorKey: navegador,
      debugShowCheckedModeBanner: false,
      theme: Tema.tema,
      home: const _Arranque(),
    );
  }
}

/// Decide qué mostrar: vinculación (sin token), la cámara de la tablet o la pantalla del celular
/// (personal o de cuadrilla).
class _Arranque extends StatefulWidget {
  const _Arranque();

  @override
  State<_Arranque> createState() => _ArranqueState();
}

class _ArranqueState extends State<_Arranque> {
  bool? _vinculada;

  @override
  void initState() {
    super.initState();
    _iniciar();
  }

  Future<void> _iniciar() async {
    if (await FaceEmbedder.modeloPresente()) {
      try {
        await FaceEmbedder.instance.cargar();
      } catch (_) {}
    }
    await AntiSpoof.instance.cargar();
    await SalidaKiosco.instance.cargar();
    final token = await SecureStore.token();
    EstadoKiosco.instance.aplicarInfo(await SecureStore.info());
    EstadoKiosco.instance.aplicarZonaGuardada(await SecureStore.zona());
    if (token != null) {
      await _entrar();
    }
    if (!mounted) return;
    setState(() => _vinculada = token != null);
  }

  /// La tablet queda fija en pantalla y siempre encendida; los celulares se usan como cualquier app.
  Future<void> _entrar() async {
    await ModoKiosco.registrarModo(EstadoKiosco.instance.modo);
    if (EstadoKiosco.instance.movil) {
      // Un celular nunca queda fijo en pantalla (por si antes estuvo vinculado como tablet).
      await ModoKiosco.desactivar();
      await WakelockPlus.disable();
      await SystemChrome.setEnabledSystemUIMode(SystemUiMode.edgeToEdge);
      await SyncService.instance.iniciar();
    } else {
      await SyncService.instance.iniciar();
      await ModoKiosco.activar();
    }
  }

  /// RH desvinculó o desactivó el equipo: se borra la vinculación y se vuelve a pedir un código.
  /// La cola de checadas se conserva y se envía en cuanto el equipo queda vinculado de nuevo.
  Future<void> _desvincular() async {
    SyncService.instance.detener();
    await ModoKiosco.desactivar();
    await SalidaKiosco.instance.olvidar();
    await SecureStore.borrarVinculacion();
    EstadoKiosco.instance
      ..modo = 'TABLET'
      ..empleadoId = null
      ..desvinculado = false;
    if (mounted) setState(() => _vinculada = false);
  }

  @override
  Widget build(BuildContext context) {
    if (_vinculada == null) {
      return const Scaffold(body: Center(child: CircularProgressIndicator()));
    }
    if (_vinculada == false) {
      return VincularScreen(alVincular: () async {
        EstadoKiosco.instance.aplicarInfo(await SecureStore.info());
        await _entrar();
        if (mounted) setState(() => _vinculada = true);
      });
    }
    if (EstadoKiosco.instance.movil) {
      return PersonalHomeScreen(alDesvincular: _desvincular);
    }
    return HomeScreen(alDesvincular: _desvincular);
  }
}
