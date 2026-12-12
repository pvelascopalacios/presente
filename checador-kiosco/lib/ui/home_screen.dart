import 'dart:math' as math;
import 'dart:async';

import 'package:camera/camera.dart';
import 'package:flutter/material.dart';

import '../data/api_client.dart';
import '../data/plantillas_store.dart';
import '../face/face_analyzer.dart';
import '../face/face_embedder.dart';
import '../face/matcher.dart';
import '../face/prueba_vida.dart';
import '../services/camara.dart';
import '../services/checada_service.dart';
import '../services/gafete_checada.dart';
import '../services/estado_kiosco.dart';
import '../services/sync_service.dart';
import 'acuerdo_screen.dart';
import 'enrolamiento_screen.dart';
import 'pin_screen.dart';
import 'resultado_screen.dart';
import 'widgets/dos_paneles.dart';
import 'tema.dart';
import 'widgets/aviso_camara.dart';
import 'widgets/barra_estado.dart';
import 'widgets/reloj.dart';
import 'widgets/vista_camara.dart';
import 'widgets/marca_presente.dart';
import 'widgets/salida_kiosco_ui.dart';
import 'widgets/aro_guia.dart';

/// Pantalla principal: la cámara reconoce el rostro sin que el empleado toque nada.
class HomeScreen extends StatefulWidget {
  const HomeScreen({super.key, this.alDesvincular});

  /// Borra la vinculación y regresa a la pantalla de vincular (cuando el servidor ya no reconoce la tablet).
  final Future<void> Function()? alDesvincular;

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> with WidgetsBindingObserver {
  CameraController? _camara;
  bool _procesando = false;
  bool _capturando = false;
  int _cuadrosEstables = 0;

  /// Dónde está el óvalo guía dentro del panel de la cámara (lo anota el panel al dibujarse).
  /// Con esto se exige que la cara esté dentro del óvalo, no solo en algún lugar de la imagen.
  Size? _tamPanel;
  Rect? _ovaloPanel;
  String _indicacion = 'Mira a la cámara';
  String _detalle = _detalleInicio;
  /// Cuadros alternos: en uno se busca el gafete, en el otro solo el rostro (así no se alenta la cámara).
  int _cuadroQr = 0;

  static String get _detalleInicio => GafeteChecada.instance.disponible
      ? 'Te reconocemos sin tocar nada, o muestra tu gafete'
      : 'Te reconocemos en menos de un segundo, sin tocar nada';
  bool _rostroVisto = false;
  bool _facialDisponible = false;
  Timer? _limpiarMensaje;
  /// Si la cámara no se pudo abrir (permiso negado, sin frontal…), el inicio muestra qué hacer.
  CamaraError? _errorCamara;
  bool _abriendoCamara = false;

  /// Prueba de vida en curso: mientras exista, los cuadros del video van a ella y no al reconocimiento.
  SesionPruebaVida? _sesionVida;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _iniciar();
  }

  Future<void> _iniciar() async {
    if (_abriendoCamara) return;
    _abriendoCamara = true;
    _facialDisponible = FaceEmbedder.instance.listo;
    try {
      _camara = await Camara.instance.abrir();
      _errorCamara = null;
    } on CamaraError catch (e) {
      _camara = null;
      _errorCamara = e;
    } finally {
      _abriendoCamara = false;
    }
    if (!mounted) return;
    setState(() {});
    await _reanudar();
  }

  Future<void> _reanudar() async {
    final c = _camara;
    if (c == null || !_facialDisponible) return;
    // El reconocimiento usa los cuadros del video: se guardan para analizar el último.
    FaceAnalyzer.instance.guardarCuadros = true;
    _cuadrosEstables = 0;
    if (c.value.isStreamingImages) return; // ya corre: no se reinicia la cámara (eso tarda)
    await c.startImageStream(_alCuadro);
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state != AppLifecycleState.resumed) return;
    // Al regresar de Ajustes (permiso activado) se vuelve a intentar sin tocar nada.
    if (_errorCamara != null) {
      _iniciar();
    } else {
      _reanudar();
    }
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    _limpiarMensaje?.cancel();
    Camara.instance.detenerStream();
    super.dispose();
  }

  /// Cada cuadro: detección rápida. Tres cuadros seguidos con un rostro cerca y de frente → foto.
  Future<void> _alCuadro(CameraImage imagen) async {
    FaceAnalyzer.instance.alimentarVista(imagen, _camara!);
    final vida = _sesionVida;
    if (vida != null) {
      unawaited(vida.alimentar(imagen, _camara!));
      return;
    }
    if (_procesando || _capturando) return;
    _procesando = true;
    try {
      final entrada = FaceAnalyzer.instance.aInputImage(imagen, _camara!);
      if (entrada == null) return;
      if (GafeteChecada.instance.disponible && (_cuadroQr++).isEven) {
        final qr = await FaceAnalyzer.instance.leerGafete(entrada);
        if (qr != null) {
          _capturando = true;
          unawaited(_checarGafete(qr));
          return;
        }
      }
      final caras = await FaceAnalyzer.instance.detectarRapido(entrada);
      final ancho = imagen.width < imagen.height ? imagen.width : imagen.height;
      String? aviso;
      if (caras.isEmpty) {
        _cuadrosEstables = 0;
        _mostrar(_rostroVisto ? 'Mira a la cámara' : 'Mira a la cámara',
            _detalleInicio, visto: false);
        return;
      }
      if (caras.length > 1) {
        aviso = 'Una persona a la vez';
      } else {
        final c = caras.first;
        final derecho = FaceAnalyzer.instance.tamanoDerecho(imagen.width, imagen.height);
        // Cara cortada o en la orilla: no se checa hasta verla completa (la foto es la evidencia).
        final encuadre = FaceAnalyzer.revisarEncuadre(c.boundingBox, derecho.width, derecho.height);
        final enOvalo = _revisarOvalo(c.boundingBox, derecho);
        if (c.boundingBox.width < ancho * 0.28) {
          aviso = 'Acércate un poco';
        } else if (encuadre != null) {
          aviso = encuadre;
        } else if (enOvalo != null) {
          aviso = enOvalo;
        } else if ((c.headEulerAngleY ?? 0).abs() > 18 || (c.headEulerAngleX ?? 0).abs() > 18) {
          aviso = 'Mira de frente a la cámara';
        }
      }
      if (aviso != null) {
        _cuadrosEstables = 0;
        _mostrar(aviso, 'Mantente quieto un momento', visto: true);
        return;
      }
      _cuadrosEstables++;
      _mostrar('No te muevas…', 'Reconociendo', visto: true);
      if (_cuadrosEstables >= 3) {
        _capturando = true;
        unawaited(_reconocer());
      }
    } catch (e) {
      _cuadrosEstables = 0;
      FaceAnalyzer.instance.diagnostico.value = 'Error en detección: $e';
    } finally {
      _procesando = false;
    }
  }

  /// Revisa que la cara esté dentro del óvalo guía y de un tamaño parecido. null = bien.
  /// La vista de la cámara llena el panel recortando lo que sobra (BoxFit.cover), así que el óvalo se pasa a
  /// coordenadas de la imagen analizada con la misma escala y el mismo recorte. El espejo de la cámara frontal
  /// no importa: el óvalo está centrado a lo ancho.
  String? _revisarOvalo(Rect cara, Size imagen) {
    final panel = _tamPanel, ovalo = _ovaloPanel;
    if (panel == null || ovalo == null || imagen.width == 0 || imagen.height == 0) return null;
    final escala = math.max(panel.width / imagen.width, panel.height / imagen.height);
    final dx = (panel.width - imagen.width * escala) / 2, dy = (panel.height - imagen.height * escala) / 2;
    final cx = (ovalo.center.dx - dx) / escala, cy = (ovalo.center.dy - dy) / escala;
    final rx = ovalo.width / 2 / escala, ry = ovalo.height / 2 / escala;
    // El centro de la cara tiene que caer en la mitad interior del óvalo.
    final nx = (cara.center.dx - cx) / rx, ny = (cara.center.dy - cy) / ry;
    if (nx * nx + ny * ny > 0.5 * 0.5) return 'Pon tu cara dentro del óvalo';
    // La cara (de cejas a barbilla) ocupa más o menos 60 % del ancho del óvalo, que está pensado para la cabeza.
    final proporcion = cara.width / (rx * 2);
    if (proporcion < 0.42) return 'Acércate un poco';
    if (proporcion > 1.1) return 'Aléjate un poco';
    return null;
  }

  void _mostrar(String indicacion, String detalle, {required bool visto}) {
    if (!mounted) return;
    if (indicacion == _indicacion && detalle == _detalle && visto == _rostroVisto) return;
    setState(() {
      _indicacion = indicacion;
      _detalle = detalle;
      _rostroVisto = visto;
    });
  }

  Future<void> _reconocer() async {
    try {
      // Se analiza el cuadro del video que acaba de verse estable: sin detener la cámara ni tomar foto.
      var analisis = await FaceAnalyzer.instance.analizarUltimoCuadro();
      if (analisis == null) return; // la cara se movió justo en ese cuadro: se reintenta solo
      if (analisis.encuadre != null) {
        // Se movió a la orilla justo al reconocer: se pide acomodarse y se vuelve a intentar solo.
        _avisoTemporal(analisis.encuadre!, 'Así tu foto de checada sale completa');
        return;
      }
      final e = EstadoKiosco.instance;
      final todas = PlantillasStore.instance.todas;
      if (todas.isEmpty) {
        // La tablet no tiene rostros: se piden al servidor ahora mismo, sin esperar al siguiente ciclo.
        FaceAnalyzer.instance.ultimoIntento.value = 'Cara detectada, pero la tablet no tiene rostros registrados';
        unawaited(SyncService.instance.refrescarPlantillas());
        _avisoTemporal('Esta tablet aún no tiene rostros', 'Registra tu rostro o usa tu PIN.');
        return;
      }
      var m = FaceMatcher.mejor(analisis.vector, todas);
      final hora = TimeOfDay.now().format(context);
      FaceAnalyzer.instance.ultimoIntento.value = m == null
          ? '$hora · sin parecido con nadie · calidad ${analisis.calidad.toStringAsFixed(2)}'
          : '$hora · más parecido: ${m.empleado.nombre} · similitud ${m.similitud.toStringAsFixed(2)}'
              ' (acepta desde ${e.umbralDudoso.toStringAsFixed(2)}) · calidad ${analisis.calidad.toStringAsFixed(2)}';
      if (m == null || m.similitud < e.umbralDudoso) {
        _avisoTemporal('No te reconocí', 'Acércate, mira de frente con buena luz, o usa tu PIN.');
        return;
      }
      if (m.similitud < e.umbralCoincidencia) {
        // Se parece, pero no lo suficiente: nunca se registra a nombre de alguien sin estar seguros.
        // Se pide el PIN de esa persona; si no es ella, toca "No soy yo" y escribe su número.
        FaceAnalyzer.instance.ultimoIntento.value = '${FaceAnalyzer.instance.ultimoIntento.value} · se pidió PIN';
        await _abrir(PinScreen(
          numero: m.empleado.numeroEmpleado,
          nombre: m.empleado.nombre,
          aviso: 'No estoy seguro de reconocerte. Si eres tú, confirma con tu PIN.',
        ));
        return;
      }
      // Prueba de vida: un gesto al azar para descartar fotos y videos.
      String? gesto;
      if (PruebaVida.requerida(m.similitud, analisis.suplantacion)) {
        final reto = PruebaVida.alAzar();
        final sesion = SesionPruebaVida(reto);
        _sesionVida = sesion;
        _limpiarMensaje?.cancel();
        _mostrar('Hola, ${_primerNombre(m.empleado.nombre)}. ${reto.indicacion}',
            'Para confirmar que eres tú y no una foto', visto: true);
        var resultado = await sesion.esperar();
        _sesionVida = null;
        if (resultado == ResultadoReto.cumplido) {
          // Se vuelve a reconocer al terminar el gesto: tiene que ser la misma persona.
          final despues = await FaceAnalyzer.instance.analizarUltimoCuadro();
          final m2 = despues == null ? null : FaceMatcher.mejor(despues.vector, todas);
          if (despues == null || m2 == null || m2.empleado.empleadoId != m.empleado.empleadoId
              || m2.similitud < e.umbralDudoso) {
            resultado = ResultadoReto.otraCara;
          } else {
            analisis = despues;
            m = m2;
            gesto = reto.clave;
          }
        }
        if (gesto == null) {
          final motivo = resultado == ResultadoReto.otraCara ? 'OTRA_CARA' : 'SIN_GESTO';
          FaceAnalyzer.instance.ultimoIntento.value =
              '${FaceAnalyzer.instance.ultimoIntento.value} · no pasó la prueba de vida ($motivo)';
          unawaited(ChecadaService.instance.intentoVida(m, analisis, reto.clave, motivo));
          await _abrir(PinScreen(
            numero: m.empleado.numeroEmpleado,
            nombre: m.empleado.nombre,
            aviso: 'No pudimos confirmar que eres tú y no una foto. Checa con tu PIN '
                '(quedará por revisar) o regresa para intentarlo de nuevo.',
            trasPruebaVida: true,
          ));
          return;
        }
      }
      final r = await ChecadaService.instance.conRostro(m, analisis, pruebaVida: gesto);
      await _mostrarResultado(r);
    } on StateError catch (e) {
      _avisoTemporal(e.message, 'Intenta de nuevo');
    } on ApiError catch (e) {
      _avisoTemporal(e.mensaje, 'Puedes usar tu PIN');
    } catch (_) {
      _avisoTemporal('Algo salió mal', 'Intenta de nuevo o usa tu PIN');
    } finally {
      _sesionVida = null;
      _capturando = false;
      _cuadrosEstables = 0;
      if (mounted) await _reanudar();
    }
  }

  /// Gafete frente a la cámara: se registra con la foto de este momento.
  Future<void> _checarGafete(String qr) async {
    try {
      _limpiarMensaje?.cancel();
      _mostrar('Gafete leído', 'Registrando tu checada…', visto: true);
      final r = await GafeteChecada.instance.checar(qr);
      await _mostrarResultado(r);
    } on AvisoGafete catch (a) {
      _avisoTemporal(a.indicacion, a.detalle);
    } on StateError catch (e) {
      _avisoTemporal(e.message, 'Intenta de nuevo');
    } catch (_) {
      _avisoTemporal('Algo salió mal', 'Intenta de nuevo o usa tu PIN');
    } finally {
      _capturando = false;
      _cuadrosEstables = 0;
      if (mounted) await _reanudar();
    }
  }

  static String _primerNombre(String nombre) {
    final partes = nombre.trim().split(RegExp(r'\s+'));
    return partes.isEmpty || partes.first.isEmpty ? nombre : partes.first;
  }

  void _avisoTemporal(String indicacion, String detalle) {
    _mostrar(indicacion, detalle, visto: true);
    _limpiarMensaje?.cancel();
    _limpiarMensaje = Timer(const Duration(seconds: 3),
        () => _mostrar('Mira a la cámara', _detalleInicio, visto: false));
  }

  Future<void> _mostrarResultado(ResultadoChecada r) async {
    await Camara.instance.detenerStream();
    if (!mounted) return;
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => ResultadoScreen(resultado: r)));
  }

  Future<void> _abrir(Widget pantalla) async {
    _capturando = true;
    await Camara.instance.detenerStream();
    if (!mounted) return;
    await Navigator.of(context).push(MaterialPageRoute(builder: (_) => pantalla));
    // Espera a que la pantalla anterior termine de cerrarse (y suelte su stream) antes de retomar la cámara.
    await Future.delayed(const Duration(milliseconds: 600));
    _capturando = false;
    if (mounted) await _reanudar();
  }

  /// Panel técnico para enderezar la imagen si la cara sale de lado en esta posición de la tablet.
  Future<void> _ajustarCamara() async {
    await showModalBottomSheet<void>(
      context: context,
      backgroundColor: Tema.superficie,
      barrierColor: Colors.black26,
      isScrollControlled: true,
      builder: (ctx) => SafeArea(
        child: SingleChildScrollView(
          padding: const EdgeInsets.all(24),
          child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.stretch, children: [
            const Text('Ajuste de cámara', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w700)),
            const SizedBox(height: 6),
            const Text(
                'Si la imagen se ve de lado o de cabeza, toca «Girar 90°» hasta verla derecha. Solo gira lo '
                'que se ve; el reconocimiento se ajusta solo. Se guarda para esta posición de la tablet '
                '(vertical u horizontal). «Automático» quita el ajuste.',
                style: TextStyle(fontSize: 15, color: Tema.textoSuave)),
            const SizedBox(height: 16),
            Container(
              padding: const EdgeInsets.all(14),
              decoration: BoxDecoration(color: Tema.fondo, borderRadius: BorderRadius.circular(12)),
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                const Text('DIAGNÓSTICO', style: Tema.etiqueta),
                const SizedBox(height: 8),
                Builder(builder: (_) {
                  final t = PlantillasStore.instance.todas;
                  final n = t.fold<int>(0, (a, p) => a + p.vectores.length);
                  return Text('Rostros en esta tablet: ${t.length} empleados · $n plantillas',
                      style: const TextStyle(fontSize: 14));
                }),
                const SizedBox(height: 4),
                ValueListenableBuilder<String>(
                  valueListenable: FaceAnalyzer.instance.diagnostico,
                  builder: (_, v, __) => Text('Detección: $v', style: const TextStyle(fontSize: 14, color: Tema.textoSuave)),
                ),
                const SizedBox(height: 4),
                ValueListenableBuilder<String>(
                  valueListenable: FaceAnalyzer.instance.ultimoIntento,
                  builder: (_, v, __) => Text('Último intento: $v', style: const TextStyle(fontSize: 14, color: Tema.textoSuave)),
                ),
                const SizedBox(height: 10),
                SizedBox(
                  height: 44,
                  child: OutlinedButton.icon(
                    onPressed: () async {
                      await SyncService.instance.refrescarPlantillas();
                      if (ctx.mounted) Navigator.pop(ctx);
                    },
                    icon: const Icon(Icons.sync, color: Tema.texto),
                    label: const Text('Descargar rostros ahora', style: TextStyle(color: Tema.texto)),
                  ),
                ),
              ]),
            ),
            const SizedBox(height: 16),
            Row(children: [
              Expanded(
                child: SizedBox(
                  height: 56,
                  child: FilledButton.icon(
                    style: FilledButton.styleFrom(backgroundColor: Tema.acento, foregroundColor: Tema.fondo),
                    onPressed: FaceAnalyzer.instance.girarManual,
                    icon: const Icon(Icons.rotate_90_degrees_cw),
                    label: const Text('Girar 90°', style: TextStyle(fontSize: 17)),
                  ),
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: SizedBox(
                  height: 56,
                  child: OutlinedButton(
                    onPressed: FaceAnalyzer.instance.recalibrarPosicion,
                    child: const Text('Automático', style: TextStyle(fontSize: 17, color: Tema.texto)),
                  ),
                ),
              ),
            ]),
            const SizedBox(height: 12),
            SizedBox(
              height: 52,
              child: TextButton(onPressed: () => Navigator.pop(ctx), child: const Text('Listo')),
            ),
          ]),
        ),
      ),
    );
  }

  /// El servidor ya no reconoce la tablet. Se puede seguir checando: las checadas se guardan aquí y se envían
  /// cuando la tablet quede vinculada de nuevo (o cuando RH la reactive).
  Widget _avisoDesvinculada(EstadoKiosco e) => Material(
        color: Tema.avisoFondo,
        child: SafeArea(
          top: false,
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 12),
            child: Row(children: [
              const Icon(Icons.link_off, color: Tema.aviso, size: 28),
              const SizedBox(width: 14),
              Expanded(
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
                  const Text('Esta tablet ya no está vinculada',
                      style: TextStyle(fontSize: 17, fontWeight: FontWeight.w700, color: Tema.aviso)),
                  const SizedBox(height: 2),
                  Text(
                    'RH la vinculó en otro equipo, la desactivó o la cuenta está suspendida. Pide a RH un código nuevo.'
                    '${e.pendientes > 0 ? ' Hay ${e.pendientes} checada(s) guardada(s) aquí; se envían al vincularla.' : ' Las checadas se guardan aquí mientras tanto.'}',
                    style: const TextStyle(fontSize: 14, color: Tema.textoSuave),
                  ),
                ]),
              ),
              if (widget.alDesvincular != null) ...[
                const SizedBox(width: 12),
                OutlinedButton(
                  style: OutlinedButton.styleFrom(
                    foregroundColor: Tema.aviso,
                    side: const BorderSide(color: Tema.aviso),
                    padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 14),
                  ),
                  onPressed: _confirmarVincular,
                  child: const Text('Tengo un código nuevo'),
                ),
              ],
            ]),
          ),
        ),
      );

  Future<void> _confirmarVincular() async {
    final si = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('¿Vincular de nuevo?'),
        content: const Text('Necesitas el código de 8 caracteres que RH genera en Tablets. '
            'Las checadas guardadas en la tablet se conservan y se envían al terminar.'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(context, false), child: const Text('Cancelar')),
          FilledButton(onPressed: () => Navigator.pop(context, true), child: const Text('Sí, tengo el código')),
        ],
      ),
    );
    if (si == true) await widget.alDesvincular?.call();
  }

  @override
  Widget build(BuildContext context) {
    final error = _errorCamara;
    if (error != null) {
      return Scaffold(
        body: AvisoCamara(problema: error.problema, detalle: error.detalle, reintentar: _iniciar),
      );
    }
    final c = _camara;
    final chico = MediaQuery.sizeOf(context).shortestSide < 600; // celular
    return Scaffold(
      // Aviso de tablet desvinculada y, mientras RH tiene la tablet fuera del modo kiosco, la franja de pausa.
      bottomNavigationBar: ListenableBuilder(
        listenable: EstadoKiosco.instance,
        builder: (context, _) => Column(mainAxisSize: MainAxisSize.min, children: [
          if (EstadoKiosco.instance.desvinculado) _avisoDesvinculada(EstadoKiosco.instance),
          const FranjaPausaKiosco(),
        ]),
      ),
      body: SafeArea(
        child: Padding(
          padding: EdgeInsets.all(chico ? 12 : 24),
          child: DosPaneles(
            anchoLateral: chico ? 300 : 400,
            separacion: chico ? 12 : 24,
            flexPrincipal: 5,
            flexLateral: 4,
            anchoMaxVertical: 560,
            principal: _panelCamara(c, chico),
            lateral: ListenableBuilder(
              listenable: EstadoKiosco.instance,
              builder: (context, _) => LayoutBuilder(
                // Si no cabe todo (celular o pantalla baja), el panel se compacta y se desliza: nunca se desborda.
                builder: (context, r) => r.maxHeight < 640 ? _lateralCompacto(chico) : _lateralCompleto(),
              ),
            ),
          ),
        ),
      ),
    );

  }

  /// Cámara con el óvalo guía; el óvalo se ajusta al alto disponible.
  Widget _panelCamara(CameraController? c, bool chico) {
    return Container(
      decoration: Tema.tarjeta(radio: chico ? 18 : 24),
      clipBehavior: Clip.antiAlias,
      child: LayoutBuilder(builder: (context, r) {
        final alto = (r.maxHeight * 0.62).clamp(160.0, 380.0);
        final ancho = alto * 0.79;
        // Se anota dónde queda el óvalo (Alignment(0, -0.2)) para revisar que la cara esté dentro.
        _tamPanel = Size(r.maxWidth, r.maxHeight);
        final centro = Offset(r.maxWidth / 2, r.maxHeight / 2 + (-0.2) * (r.maxHeight - (alto + 24)) / 2);
        _ovaloPanel = Rect.fromCenter(center: centro, width: ancho, height: alto);
        return Stack(fit: StackFit.expand, children: [
          if (c != null && c.value.isInitialized) VistaCamara(controller: c),
          Align(
            alignment: const Alignment(0, -0.2),
            child: AroGuia(
              ancho: ancho,
              alto: alto,
              visto: _rostroVisto,
              reconociendo: _indicacion == 'No te muevas…',
              gesto: _sesionVida != null,
            ),
          ),
          // Indicación en una píldora oscura: se lee con cualquier fondo.
          Positioned(
            left: 12,
            right: 12,
            bottom: chico ? 10 : 24,
            child: Center(
              child: Container(
                padding: EdgeInsets.symmetric(horizontal: chico ? 16 : 24, vertical: chico ? 8 : 12),
                decoration: BoxDecoration(color: Tema.velo, borderRadius: BorderRadius.circular(chico ? 18 : 24)),
                child: Column(mainAxisSize: MainAxisSize.min, children: [
                  if (_sesionVida != null) ...[
                    const Row(mainAxisSize: MainAxisSize.min, children: [
                      Icon(Icons.verified_user_outlined, size: 18, color: Tema.aviso),
                      SizedBox(width: 6),
                      Text('Prueba de vida', style: TextStyle(fontSize: 14, color: Tema.aviso, fontWeight: FontWeight.w600)),
                    ]),
                    const SizedBox(height: 4),
                  ],
                  Text(_indicacion,
                      textAlign: TextAlign.center,
                      style: TextStyle(fontSize: chico ? 20 : 28, fontWeight: FontWeight.w600)),
                  const SizedBox(height: 2),
                  Text(_facialDisponible ? _detalle : 'Reconocimiento facial no disponible en esta tablet: usa tu PIN',
                      textAlign: TextAlign.center,
                      maxLines: 2,
                      overflow: TextOverflow.ellipsis,
                      style: TextStyle(fontSize: chico ? 13 : 15, color: Tema.textoSuave)),
                ]),
              ),
            ),
          ),
        ]);
      }),
    );
  }

  Widget _encabezado() {
    final e = EstadoKiosco.instance;
    return Row(crossAxisAlignment: CrossAxisAlignment.center, children: [
      // Mantener presionado 5 s: PIN de RH para sacar la tablet del modo kiosco unos minutos.
      const GestoSalida(child: MarcaPresente(tamano: 34)),
      const SizedBox(width: 10),
      Expanded(child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      Text(e.sucursal.isEmpty ? 'Presente' : e.sucursal, style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w600)),
      // Mantener presionado: ajuste técnico de la cámara y diagnóstico (no se anuncia al empleado).
      GestureDetector(
        onLongPress: _ajustarCamara,
        child: Text('Tablet ${e.codigoDispositivo}', style: const TextStyle(fontSize: 13, color: Tema.textoTenue)),
      ),
      ])),
    ]);
  }

  Widget _botonPin({double alto = 60}) => SizedBox(
        height: alto,
        child: FilledButton.icon(
          style: FilledButton.styleFrom(
              backgroundColor: Tema.acento,
              foregroundColor: Tema.fondo,
              shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14))),
          onPressed: () => _abrir(const PinScreen()),
          icon: const Icon(Icons.dialpad),
          label: const Text('Checar con mi PIN', style: TextStyle(fontSize: 17, fontWeight: FontWeight.w700)),
        ),
      );

  /// Botones secundarios: se acomodan en varias líneas si no caben.
  Widget _enlaces() => Wrap(spacing: 4, runSpacing: 0, children: [
        TextButton(
            onPressed: () => _abrir(const EnrolamientoScreen()),
            child: const Text('Registrar mi rostro', style: TextStyle(color: Tema.textoSuave))),
        TextButton(
            onPressed: () => _abrir(const AcuerdoScreen()),
            child: const Text('Firmar acuerdo', style: TextStyle(color: Tema.textoSuave))),
      ]);

  /// Fila de "Últimas checadas": iniciales, nombre, tipo y hora, con flecha de entrada o salida.
  Widget _filaReciente(ChecadaReciente r) {
    final (fondo, color, icono, tipo) = switch (r.tipo) {
      'ENTRADA' => (Tema.acentoFondo, Tema.acentoTexto, Icons.south_east, 'Entrada'),
      'SALIDA' => (Tema.salidaFondo, Tema.salida, Icons.north_east, 'Salida'),
      _ => (Tema.avisoFondo, Tema.aviso, Icons.schedule, 'Guardada'),
    };
    return Padding(
      padding: const EdgeInsets.only(bottom: 10),
      child: Row(children: [
        Container(
          width: 36,
          height: 36,
          alignment: Alignment.center,
          decoration: BoxDecoration(color: fondo, shape: BoxShape.circle),
          child: Text(_iniciales(r.nombre), style: TextStyle(fontSize: 13, fontWeight: FontWeight.w700, color: color)),
        ),
        const SizedBox(width: 10),
        Expanded(
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(r.nombre, maxLines: 1, overflow: TextOverflow.ellipsis,
                style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w600)),
            Text.rich(
              TextSpan(text: '$tipo · ${r.hora} · ', children: [
                TextSpan(text: r.estado,
                    style: r.revisar ? const TextStyle(color: Tema.aviso, fontWeight: FontWeight.w600) : null),
              ]),
              maxLines: 1, overflow: TextOverflow.ellipsis,
              style: const TextStyle(fontSize: 13, color: Tema.textoTenue),
            ),
          ]),
        ),
        const SizedBox(width: 8),
        Icon(icono, size: 20, color: color),
      ]),
    );
  }

  static String _iniciales(String nombre) {
    final partes = nombre.trim().split(RegExp(r'\s+')).where((p) => p.isNotEmpty).toList();
    if (partes.isEmpty) return '?';
    final a = partes.first[0];
    final b = partes.length > 1 ? partes[1][0] : '';
    return (a + b).toUpperCase();
  }

  /// Tablet con espacio: reloj grande, tarjeta del PIN y lista de últimas checadas.
  Widget _lateralCompleto() {
    final e = EstadoKiosco.instance;
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
      _encabezado(),
      const SizedBox(height: 16),
      Container(padding: const EdgeInsets.all(20), decoration: Tema.tarjeta(), child: const Reloj()),
      const SizedBox(height: 16),
      Container(
        padding: const EdgeInsets.all(18),
        decoration: Tema.tarjeta(),
        child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          const Text('¿La cámara no te reconoce?', style: TextStyle(fontSize: 16, fontWeight: FontWeight.w600)),
          const SizedBox(height: 4),
          const Text('Teclea tu número y PIN; la tablet tomará tu foto.', style: TextStyle(fontSize: 14, color: Tema.textoSuave)),
          const SizedBox(height: 12),
          _botonPin(),
        ]),
      ),
      const SizedBox(height: 16),
      Expanded(
        child: Container(
          padding: const EdgeInsets.all(18),
          decoration: Tema.tarjeta(),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            const Text('ÚLTIMAS CHECADAS', style: Tema.etiqueta),
            const SizedBox(height: 10),
            Expanded(
              child: ListView.builder(
                padding: EdgeInsets.zero,
                itemCount: e.recientes.length,
                itemBuilder: (context, i) => _filaReciente(e.recientes[i]),
              ),
            ),
          ]),
        ),
      ),
      const SizedBox(height: 12),
      _enlaces(),
      const BarraEstado(),
    ]);
  }

  /// Poco espacio (celular, o tablet chica en horizontal): lo esencial arriba y todo se desliza.
  Widget _lateralCompacto(bool chico) {
    final e = EstadoKiosco.instance;
    return SingleChildScrollView(
      child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Expanded(child: _encabezado()),
          // Reloj reducido para que quepa.
          SizedBox(height: 56, child: FittedBox(alignment: Alignment.topRight, child: const Reloj())),
        ]),
        const SizedBox(height: 10),
        _botonPin(alto: 52),
        if (e.recientes.isNotEmpty) ...[
          const SizedBox(height: 12),
          const Text('ÚLTIMAS CHECADAS', style: Tema.etiqueta),
          const SizedBox(height: 8),
          for (final r in e.recientes.take(3)) _filaReciente(r),
        ],
        const SizedBox(height: 4),
        _enlaces(),
        const BarraEstado(),
      ]),
    );
  }
}
