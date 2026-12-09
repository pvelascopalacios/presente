import 'dart:async';

import 'package:flutter/material.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../data/plantillas_store.dart';
import '../../face/face_embedder.dart';
import '../../services/camara.dart';
import '../../services/estado_kiosco.dart';
import '../../services/sync_service.dart';
import '../../services/checada_service.dart';
import '../../services/ubicacion_service.dart';
import '../../services/zona_checado.dart';
import '../acuerdo_screen.dart';
import '../enrolamiento_screen.dart';
import '../pin_screen.dart';
import '../tema.dart';
import '../widgets/aviso_ubicacion.dart';
import '../widgets/barra_estado.dart';
import '../widgets/enlace_privacidad.dart';
import '../widgets/fila_reciente.dart';
import '../widgets/marca_presente.dart';
import '../widgets/reloj.dart';
import 'captura_rostro_screen.dart';
import 'fuera_de_zona_screen.dart';

/// Pantalla de los celulares: hora, dónde estás y un botón para checar.
/// · Personal (checada móvil): saluda a su dueño y solo él checa.
/// · Cuadrilla: muestra el equipo y su sucursal; checa cualquiera de la sucursal, uno tras otro.
/// La ubicación se pide al abrir y al checar; nunca en segundo plano. La cámara solo se
/// enciende mientras se checa.
class PersonalHomeScreen extends StatefulWidget {
  /// RH desvinculó este celular: se borra la vinculación y se vuelve a pedir un código.
  final Future<void> Function() alDesvincular;

  const PersonalHomeScreen({super.key, required this.alDesvincular});

  @override
  State<PersonalHomeScreen> createState() => _PersonalHomeScreenState();
}

class _PersonalHomeScreenState extends State<PersonalHomeScreen> with WidgetsBindingObserver {
  bool _ocupado = false;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    // Antes de la ventana de permiso de Android se explica para qué es la ubicación (Google Play).
    UbicacionService.instance.avisoPrevio ??= mostrarAvisoUbicacion;
    UbicacionService.instance.actualizar();
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      UbicacionService.instance.actualizar();
      SyncService.instance.alReanudar();
    }
  }

  /// Con rostros en este celular se checa con la cámara; si no, directo con PIN.
  bool get _conRostro {
    final e = EstadoKiosco.instance;
    if (!FaceEmbedder.instance.listo) return false;
    if (e.cuadrilla) return PlantillasStore.instance.todas.isNotEmpty;
    return e.metodoChecada == 'FACIAL' && PlantillasStore.instance.todas.any((p) => p.empleadoId == e.empleadoId);
  }

  Future<void> _checar({bool forzarPin = false}) async {
    if (_ocupado) return;
    setState(() => _ocupado = true);
    try {
      // La ubicación se toma (o se refresca) antes de abrir la cámara.
      if (!await _dentroDeZona()) return;
      unawaited(UbicacionService.instance.paraChecada());
      if (_conRostro && !forzarPin) {
        await _abrir(const CapturaRostroScreen(), necesitaCamara: false);
      } else {
        final e = EstadoKiosco.instance;
        await _abrir(e.personal ? PinScreen(numero: e.numeroEmpleado, nombre: e.empleado) : const PinScreen());
      }
    } finally {
      if (mounted) setState(() => _ocupado = false);
    }
  }

  /// Zona "No dejar checar": fuera de la zona no se abre la cámara. Sin GPS o con GPS impreciso se
  /// deja checar (el servidor la marca para revisión): nadie se queda sin checar por la señal.
  Future<bool> _dentroDeZona() async {
    final z = EstadoKiosco.instance.zona;
    if (z == null || !z.bloquea) return true;
    var u = UbicacionService.instance.estado.value;
    final vieja = u.tomadaEn == null || DateTime.now().difference(u.tomadaEn!) > const Duration(seconds: 30);
    if (!u.tiene || vieja) {
      u = await UbicacionService.instance
          .actualizar()
          .timeout(const Duration(seconds: 15), onTimeout: () => UbicacionService.instance.estado.value);
    }
    final m = medirZona(z, u);
    if (m.resultado != ResultadoZona.fuera) return true;
    unawaited(ChecadaService.instance.intentoZona(u));
    if (!mounted) return false;
    final seguir = await Navigator.of(context)
        .push<bool>(MaterialPageRoute(builder: (_) => FueraDeZonaScreen(distanciaM: m.distanciaM ?? 0)));
    return seguir == true && mounted;
  }

  /// Abre una pantalla que usa la cámara y la apaga al volver.
  Future<void> _abrir(Widget pantalla, {bool necesitaCamara = true}) async {
    if (necesitaCamara) {
      try {
        await Camara.instance.abrir();
      } on CamaraError {
        // La pantalla de captura sabe explicar qué falta (permiso, cámara frontal…).
        pantalla = const CapturaRostroScreen();
      }
    }
    if (!mounted) return;
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => pantalla));
    // Ojo: si esa pantalla se reemplaza por otra (rostro → PIN → resultado), este await termina
    // aunque la cámara se siga usando. Se apaga solo cuando de verdad se volvió a esta pantalla.
    while (mounted && !(ModalRoute.of(context)?.isCurrent ?? true)) {
      await Future.delayed(const Duration(milliseconds: 300));
    }
    await Camara.instance.cerrar();
  }

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: EstadoKiosco.instance,
      builder: (context, _) {
        final e = EstadoKiosco.instance;
        if (e.desvinculado) return _desvinculado(e);
        final primerNombre = e.empleado.isEmpty ? '' : e.empleado.split(' ').first;
        final titulo = e.cuadrilla
            ? (e.codigoDispositivo.isEmpty ? 'Celular de cuadrilla' : e.codigoDispositivo)
            : (primerNombre.isEmpty ? 'Hola' : 'Hola, $primerNombre');
        return Scaffold(
          body: SafeArea(
            child: SingleChildScrollView(
              padding: const EdgeInsets.fromLTRB(20, 16, 20, 20),
              child: Center(
                child: ConstrainedBox(
                  constraints: const BoxConstraints(maxWidth: 480),
                  child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                    // Encabezado con el logo de Presente.
                    Row(children: [
                      const MarcaPresente(tamano: 44),
                      const SizedBox(width: 12),
                      Expanded(
                        child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                          Text(titulo,
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: const TextStyle(fontSize: 24, fontWeight: FontWeight.w700, height: 1.1)),
                          const SizedBox(height: 2),
                          Text(e.sucursal.isEmpty ? 'Presente' : e.sucursal,
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: const TextStyle(fontSize: 14, color: Tema.textoTenue)),
                        ]),
                      ),
                    ]),
                    const SizedBox(height: 16),
                    Container(
                      padding: const EdgeInsets.all(18),
                      decoration: Tema.tarjeta(),
                      child: const FittedBox(alignment: Alignment.centerLeft, fit: BoxFit.scaleDown, child: Reloj()),
                    ),
                    const SizedBox(height: 12),
                    const _TarjetaUbicacion(),
                    const SizedBox(height: 16),
                    SizedBox(
                      height: 64,
                      child: FilledButton.icon(
                        style: FilledButton.styleFrom(
                          backgroundColor: Tema.acento,
                          foregroundColor: Tema.fondo,
                          shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16)),
                        ),
                        onPressed: _ocupado ? null : () => _checar(),
                        icon: Icon(_conRostro ? Icons.face : Icons.dialpad, size: 26),
                        label: Text(
                            e.cuadrilla
                                ? (_conRostro ? 'Checar' : 'Checar con número y PIN')
                                : (_conRostro ? 'Checar con mi rostro' : 'Checar con mi PIN'),
                            style: const TextStyle(fontSize: 19, fontWeight: FontWeight.w700)),
                      ),
                    ),
                    if (_conRostro)
                      TextButton(
                        onPressed: _ocupado ? null : () => _checar(forzarPin: true),
                        child: Text(e.cuadrilla ? 'Checar con número y PIN' : 'Usar mi PIN en lugar del rostro',
                            style: const TextStyle(color: Tema.textoSuave)),
                      ),
                    if (e.pendientes > 0) ...[
                      const SizedBox(height: 8),
                      Container(
                        padding: const EdgeInsets.all(12),
                        decoration: BoxDecoration(color: Tema.avisoFondo, borderRadius: BorderRadius.circular(12)),
                        child: Row(children: [
                          const Icon(Icons.wifi_off, color: Tema.aviso, size: 20),
                          const SizedBox(width: 10),
                          Expanded(
                            child: Text(
                              'Sin señal: ${e.pendientes} checada${e.pendientes == 1 ? '' : 's'} se enviará${e.pendientes == 1 ? '' : 'n'} '
                              'sola${e.pendientes == 1 ? '' : 's'} al volver. Ya quedó guardada la hora.',
                              style: const TextStyle(fontSize: 14, color: Tema.aviso),
                            ),
                          ),
                        ]),
                      ),
                    ],
                    if (e.recientes.isNotEmpty) ...[
                      const SizedBox(height: 16),
                      Container(
                        padding: const EdgeInsets.fromLTRB(14, 12, 14, 8),
                        decoration: Tema.tarjeta(radio: 16),
                        child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                          Text(e.cuadrilla ? 'ÚLTIMAS CHECADAS' : 'TUS ÚLTIMAS CHECADAS', style: Tema.etiqueta),
                          const SizedBox(height: 4),
                          for (final r in e.recientes) FilaReciente(checada: r, conNombre: e.cuadrilla),
                        ]),
                      ),
                    ],
                    const SizedBox(height: 12),
                    Wrap(spacing: 4, children: [
                      TextButton(
                        onPressed: _ocupado
                            ? null
                            : () async {
                                await _abrir(const EnrolamientoScreen());
                                // Su rostro recién registrado se baja de inmediato para poder checar con él.
                                await SyncService.instance.refrescarPlantillas();
                                if (mounted) setState(() {});
                              },
                        child: const Text('Registrar mi rostro', style: TextStyle(color: Tema.textoSuave)),
                      ),
                      TextButton(
                        onPressed: _ocupado ? null : () => _abrir(const AcuerdoScreen(), necesitaCamara: false),
                        child: const Text('Firmar acuerdo', style: TextStyle(color: Tema.textoSuave)),
                      ),
                    ]),
                    const SizedBox(height: 4),
                    const BarraEstado(),
                    const SizedBox(height: 8),
                    Text(
                      e.cuadrilla
                          ? 'La ubicación se guarda solo al checar. La app no sigue a nadie durante el día.'
                          : 'Tu ubicación se guarda solo cuando checas. La app no te sigue durante el día.',
                      style: const TextStyle(fontSize: 12, color: Tema.textoTenue),
                    ),
                    const Align(alignment: Alignment.centerLeft, child: EnlacePrivacidad()),
                  ]),
                ),
              ),
            ),
          ),
        );
      },
    );
  }

  Widget _desvinculado(EstadoKiosco e) => Scaffold(
        body: SafeArea(
          child: Padding(
            padding: const EdgeInsets.all(24),
            child: Column(mainAxisAlignment: MainAxisAlignment.center, crossAxisAlignment: CrossAxisAlignment.stretch, children: [
              const Icon(Icons.phonelink_erase, size: 56, color: Tema.aviso),
              const SizedBox(height: 16),
              const Text('Este celular ya no puede checar',
                  textAlign: TextAlign.center, style: TextStyle(fontSize: 24, fontWeight: FontWeight.w700)),
              const SizedBox(height: 8),
              Text(
                (e.cuadrilla
                    ? 'RH lo desactivó o generó un código nuevo para otro celular. Si deben seguir checando aquí, '
                        'pidan a RH un código nuevo.'
                    : 'RH lo desvinculó o te quitó la checada móvil. Si debes seguir checando desde aquí, '
                        'pide a RH un código nuevo.') +
                    (e.pendientes > 0 ? '\n\nOjo: hay ${e.pendientes} checada(s) guardada(s) sin enviar. Avísale a RH.' : ''),
                textAlign: TextAlign.center,
                style: const TextStyle(fontSize: 16, color: Tema.textoSuave),
              ),
              const SizedBox(height: 24),
              SizedBox(
                height: 56,
                child: FilledButton(
                  style: FilledButton.styleFrom(backgroundColor: Tema.acento, foregroundColor: Tema.fondo),
                  onPressed: widget.alDesvincular,
                  child: const Text('Tengo un código nuevo', style: TextStyle(fontSize: 17)),
                ),
              ),
            ]),
          ),
        ),
      );
}

/// Dónde estás ahora: dirección (o coordenadas) y precisión; si falta el GPS o el permiso, cómo activarlo.
class _TarjetaUbicacion extends StatelessWidget {
  const _TarjetaUbicacion();

  @override
  Widget build(BuildContext context) {
    return ValueListenableBuilder<EstadoUbicacion>(
      valueListenable: UbicacionService.instance.estado,
      builder: (context, u, _) {
        final (icono, titulo, detalle, accion) = _contenido(u);
        return Container(
          padding: const EdgeInsets.all(14),
          decoration: Tema.tarjeta(radio: 16, bordeColor: u.problema == ProblemaUbicacion.ninguno ? null : Tema.aviso),
          child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Icon(icono, color: u.problema == ProblemaUbicacion.ninguno ? Tema.acento : Tema.aviso),
            const SizedBox(width: 12),
            Expanded(
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text(titulo, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w600)),
                const SizedBox(height: 2),
                Text(detalle, style: const TextStyle(fontSize: 13, color: Tema.textoTenue)),
                if (accion != null) ...[
                  const SizedBox(height: 8),
                  OutlinedButton(
                    onPressed: () => UbicacionService.instance.abrirAjustes(u.problema),
                    child: Text(accion, style: const TextStyle(color: Tema.texto)),
                  ),
                ],
              ]),
            ),
            if (u.tiene)
              IconButton(
                tooltip: 'Ver en el mapa',
                onPressed: () => launchUrl(
                  Uri.parse('https://www.google.com/maps/search/?api=1&query=${u.latitud},${u.longitud}'),
                  mode: LaunchMode.externalApplication,
                ),
                icon: const Icon(Icons.map_outlined, color: Tema.textoSuave),
              ),
          ]),
        );
      },
    );
  }

  (IconData, String, String, String?) _contenido(EstadoUbicacion u) {
    if (u.buscando && !u.tiene) {
      return (Icons.my_location, 'Buscando tu ubicación…', 'Unos segundos', null);
    }
    switch (u.problema) {
      case ProblemaUbicacion.gpsApagado:
        return (Icons.location_off, 'La ubicación está apagada', 'Puedes checar, pero RH verá tu checada sin ubicación.', 'Encender ubicación');
      case ProblemaUbicacion.permisoNegado:
      case ProblemaUbicacion.permisoBloqueado:
        return (Icons.location_disabled, 'Falta el permiso de ubicación',
            'Dale permiso "mientras se usa la app". Se usa solo al checar.', 'Dar permiso');
      case ProblemaUbicacion.sinSenal:
        return (Icons.gps_not_fixed, 'No hay señal de GPS', 'Sal a un lugar abierto o intenta en un momento.', null);
      case ProblemaUbicacion.ninguno:
        break;
    }
    if (!u.tiene) {
      return (Icons.my_location, 'Ubicación', 'Se tomará al checar.', null);
    }
    final precision = u.precisionM == null ? '' : 'Precisión ±${u.precisionM!.round()} m';
    final coords = '${u.latitud!.toStringAsFixed(5)}, ${u.longitud!.toStringAsFixed(5)}';
    // Con zona de checado: dice si estás dentro, para que nadie se lleve la sorpresa al checar.
    final z = EstadoKiosco.instance.zona;
    final zona = z == null
        ? ''
        : switch (medirZona(z, u)) {
            MedicionZona(resultado: ResultadoZona.dentro) => 'Dentro de la zona',
            MedicionZona(resultado: ResultadoZona.fuera, :final distanciaM) =>
              'A ${distanciaTexto(distanciaM ?? 0)} de la sucursal',
            _ => '',
          };
    return (
      Icons.location_on,
      u.direccion ?? coords,
      [zona, if (u.direccion != null) coords, precision].where((x) => x.isNotEmpty).join(' · '),
      null,
    );
  }
}
