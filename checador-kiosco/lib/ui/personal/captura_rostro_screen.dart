import 'dart:async';

import 'package:camera/camera.dart';
import 'package:flutter/material.dart';

import '../../data/api_client.dart';
import '../../data/plantillas_store.dart';
import '../../face/face_analyzer.dart';
import '../../face/matcher.dart';
import '../../face/prueba_vida.dart';
import '../../services/camara.dart';
import '../../services/checada_service.dart';
import '../../services/gafete_checada.dart';
import '../../services/estado_kiosco.dart';
import '../../services/sync_service.dart';
import '../pin_screen.dart';
import '../resultado_screen.dart';
import '../tema.dart';
import '../widgets/aro_guia.dart';
import '../widgets/aviso_camara.dart';
import '../widgets/vista_camara.dart';

/// Checar con rostro desde un celular.
/// · Personal: busca solo a su dueño (compara 1 a 1 con su propio rostro).
/// · Cuadrilla: reconoce a cualquiera de la sucursal, como la tablet.
/// Mismas reglas que la tablet: dudoso → PIN de esa persona; nunca a nombre de alguien sin estar seguros.
/// La cámara se apaga al salir de esta pantalla.
class CapturaRostroScreen extends StatefulWidget {
  const CapturaRostroScreen({super.key});

  @override
  State<CapturaRostroScreen> createState() => _CapturaRostroScreenState();
}

class _CapturaRostroScreenState extends State<CapturaRostroScreen> {
  CameraController? _camara;
  CamaraError? _error;
  bool _procesando = false;
  bool _capturando = false;

  /// Prueba de vida en curso: mientras exista, los cuadros del video van a ella.
  SesionPruebaVida? _sesionVida;
  bool _saliendo = false;
  int _cuadrosEstables = 0;
  String _indicacion = 'Mira a la cámara';
  String _detalle = _detalleInicio;
  int _cuadroQr = 0;

  /// Cuadrilla con gafetes: también se puede mostrar el gafete (el celular personal no).
  static String get _detalleInicio =>
      GafeteChecada.instance.disponible ? 'Pon tu cara en el óvalo, o muestra tu gafete' : 'Pon tu cara dentro del óvalo';
  bool _rostroVisto = false;
  Timer? _sinExito;
  bool _sugerirPin = false;

  @override
  void initState() {
    super.initState();
    _iniciar();
  }

  Future<void> _iniciar() async {
    try {
      _camara = await Camara.instance.abrir();
      _error = null;
    } on CamaraError catch (e) {
      _camara = null;
      _error = e;
    }
    if (!mounted) return;
    setState(() {});
    // Si en 15 segundos no se logra, se ofrece el PIN más a la vista.
    _sinExito = Timer(const Duration(seconds: 15), () {
      if (mounted) setState(() => _sugerirPin = true);
    });
    await _reanudar();
  }

  Future<void> _reanudar() async {
    final c = _camara;
    if (c == null || _saliendo) return;
    FaceAnalyzer.instance.guardarCuadros = true;
    _cuadrosEstables = 0;
    if (c.value.isStreamingImages) return;
    await c.startImageStream(_alCuadro);
  }

  @override
  void dispose() {
    _saliendo = true;
    _sinExito?.cancel();
    Camara.instance.detenerStream();
    super.dispose();
  }

  Future<void> _alCuadro(CameraImage imagen) async {
    final c = _camara;
    if (c == null) return;
    FaceAnalyzer.instance.alimentarVista(imagen, c);
    final vida = _sesionVida;
    if (vida != null) {
      unawaited(vida.alimentar(imagen, c));
      return;
    }
    if (_procesando || _capturando) return;
    _procesando = true;
    try {
      final entrada = FaceAnalyzer.instance.aInputImage(imagen, c);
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
        _mostrar('Mira a la cámara', _detalleInicio, visto: false);
        return;
      }
      if (caras.length > 1) {
        aviso = 'Una persona a la vez';
      } else {
        final cara = caras.first;
        if (cara.boundingBox.width < ancho * 0.28) {
          aviso = 'Acerca un poco el celular';
        } else if ((cara.headEulerAngleY ?? 0).abs() > 18 || (cara.headEulerAngleX ?? 0).abs() > 18) {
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
      if (_cuadrosEstables >= 2) {
        _capturando = true;
        unawaited(_reconocer());
      }
    } catch (_) {
      _cuadrosEstables = 0;
    } finally {
      _procesando = false;
    }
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
    var reanudar = true;
    try {
      var analisis = await FaceAnalyzer.instance.analizarUltimoCuadro();
      if (analisis == null) return;
      final e = EstadoKiosco.instance;
      final candidatos = e.personal
          ? PlantillasStore.instance.todas.where((p) => p.empleadoId == e.empleadoId).toList()
          : PlantillasStore.instance.todas;
      if (candidatos.isEmpty) {
        unawaited(SyncService.instance.refrescarPlantillas());
        _mostrar(e.personal ? 'Tu rostro aún no está en este celular' : 'Este celular aún no tiene rostros',
            'Usa tu PIN o pide a RH un código para registrar tu rostro.', visto: true);
        setState(() => _sugerirPin = true);
        return;
      }
      var m = FaceMatcher.mejor(analisis.vector, candidatos);
      if (m == null || m.similitud < e.umbralDudoso) {
        // En cuadrilla puede ser alguien que se registró hoy: se bajan los rostros de nuevo.
        if (e.cuadrilla) unawaited(SyncService.instance.refrescarPlantillas());
        _mostrar('No te reconocí', 'Busca buena luz y mira de frente, o usa tu PIN.', visto: true);
        setState(() => _sugerirPin = true);
        return;
      }
      if (m.similitud < e.umbralCoincidencia) {
        reanudar = false;
        await _pin(
          numero: m.empleado.numeroEmpleado,
          nombre: m.empleado.nombre,
          aviso: 'No estoy seguro de reconocerte. Si eres tú, confirma con tu PIN.',
        );
        return;
      }
      // Prueba de vida: un gesto al azar para descartar fotos y videos.
      String? gesto;
      if (PruebaVida.requerida(m.similitud, analisis.suplantacion)) {
        final reto = PruebaVida.alAzar();
        final sesion = SesionPruebaVida(reto);
        _sesionVida = sesion;
        // Igual que la tablet: saluda por nombre (en cuadrilla, así cada quien sabe que es su turno).
        final nombre = m.empleado.nombre.trim().split(RegExp(r'\s+')).first;
        _mostrar(nombre.isEmpty ? reto.indicacion : 'Hola, $nombre. ${reto.indicacion}',
            'Para confirmar que eres tú y no una foto', visto: true);
        var resultado = await sesion.esperar();
        _sesionVida = null;
        if (resultado == ResultadoReto.cumplido) {
          final despues = await FaceAnalyzer.instance.analizarUltimoCuadro();
          final m2 = despues == null ? null : FaceMatcher.mejor(despues.vector, candidatos);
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
          unawaited(ChecadaService.instance.intentoVida(m, analisis, reto.clave, motivo));
          reanudar = false;
          await _pin(
            numero: m.empleado.numeroEmpleado,
            nombre: m.empleado.nombre,
            aviso: 'No pudimos confirmar que eres tú y no una foto. Checa con tu PIN (quedará por revisar) '
                'o regresa para intentarlo de nuevo.',
            trasPruebaVida: true,
          );
          return;
        }
      }
      final r = await ChecadaService.instance.conRostro(m, analisis, pruebaVida: gesto);
      reanudar = false;
      await Camara.instance.detenerStream();
      if (!mounted) return;
      await Navigator.of(context).pushReplacement(MaterialPageRoute(builder: (_) => ResultadoScreen(resultado: r)));
    } on StateError catch (err) {
      _mostrar(err.message, 'Intenta de nuevo', visto: true);
    } on ApiError catch (err) {
      _mostrar(err.mensaje, 'Puedes usar tu PIN', visto: true);
      setState(() => _sugerirPin = true);
    } catch (_) {
      _mostrar('Algo salió mal', 'Intenta de nuevo o usa tu PIN', visto: true);
    } finally {
      _sesionVida = null;
      _capturando = false;
      _cuadrosEstables = 0;
      if (reanudar && mounted) {
        // Pausa breve para que se alcance a leer el aviso antes de volver a intentar.
        await Future.delayed(const Duration(milliseconds: 1200));
        await _reanudar();
      }
    }
  }

  /// Gafete frente a la cámara (solo cuadrilla): se registra con la foto de este momento y la ubicación.
  Future<void> _checarGafete(String qr) async {
    var reanudar = true;
    try {
      _mostrar('Gafete leído', 'Registrando tu checada…', visto: true);
      final r = await GafeteChecada.instance.checar(qr);
      reanudar = false;
      await Camara.instance.detenerStream();
      if (!mounted) return;
      await Navigator.of(context).pushReplacement(MaterialPageRoute(builder: (_) => ResultadoScreen(resultado: r)));
    } on AvisoGafete catch (a) {
      _mostrar(a.indicacion, a.detalle, visto: true);
    } on StateError catch (err) {
      _mostrar(err.message, 'Intenta de nuevo', visto: true);
    } catch (_) {
      _mostrar('Algo salió mal', 'Intenta de nuevo o usa tu PIN', visto: true);
    } finally {
      _capturando = false;
      _cuadrosEstables = 0;
      if (reanudar && mounted) {
        await Future.delayed(const Duration(milliseconds: 1500));
        await _reanudar();
      }
    }
  }

  /// PIN: en el celular personal ya va con el número del dueño; en cuadrilla, con el de la persona que
  /// se pareció (o vacío para que escriba su número). La pantalla de PIN toma la foto y registra; el
  /// resultado regresa directo a la pantalla principal del celular.
  Future<void> _pin({String? numero, String? nombre, String? aviso, bool trasPruebaVida = false}) async {
    _capturando = true;
    await Camara.instance.detenerStream();
    if (!mounted) return;
    final e = EstadoKiosco.instance;
    final pantalla = e.personal
        ? PinScreen(numero: e.numeroEmpleado, nombre: e.empleado, aviso: aviso, trasPruebaVida: trasPruebaVida)
        : PinScreen(numero: numero, nombre: nombre, aviso: aviso, trasPruebaVida: trasPruebaVida);
    await Navigator.of(context).pushReplacement(MaterialPageRoute(builder: (_) => pantalla));
  }

  @override
  Widget build(BuildContext context) {
    final error = _error;
    if (error != null) {
      return Scaffold(body: AvisoCamara(problema: error.problema, detalle: error.detalle, reintentar: _iniciar));
    }
    final c = _camara;
    return Scaffold(
      body: SafeArea(
        child: Padding(
          padding: const EdgeInsets.all(12),
          child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
            Row(children: [
              IconButton(onPressed: () => Navigator.of(context).pop(), icon: const Icon(Icons.close), tooltip: 'Cancelar'),
              const SizedBox(width: 4),
              Expanded(
                child: Text(GafeteChecada.instance.disponible ? 'Checar con rostro o gafete' : 'Checar con mi rostro', style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w600)),
              ),
            ]),
            const SizedBox(height: 8),
            Expanded(
              child: Container(
                decoration: Tema.tarjeta(radio: 18),
                clipBehavior: Clip.antiAlias,
                child: LayoutBuilder(builder: (context, r) {
                  final alto = (r.maxHeight * 0.62).clamp(160.0, 380.0);
                  final ancho = alto * 0.79;
                  return Stack(fit: StackFit.expand, children: [
                    if (c != null && c.value.isInitialized) VistaCamara(controller: c),
                    Align(
                      alignment: const Alignment(0, -0.2),
                      child: AroGuia(
                        ancho: ancho,
                        alto: alto,
                        visto: _rostroVisto,
                        reconociendo: _indicacion == 'No te muevas…',
                        // Prueba de vida en curso: ámbar mientras hace el gesto, igual que la tablet.
                        gesto: _sesionVida != null,
                      ),
                    ),
                    // Indicación en una píldora oscura, igual que en la tablet.
                    Positioned(
                      left: 12,
                      right: 12,
                      bottom: 12,
                      child: Center(
                        child: Container(
                          padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
                          decoration: BoxDecoration(color: Tema.velo, borderRadius: BorderRadius.circular(18)),
                          child: Column(mainAxisSize: MainAxisSize.min, children: [
                            Text(_indicacion,
                                textAlign: TextAlign.center,
                                style: const TextStyle(fontSize: 20, fontWeight: FontWeight.w600)),
                            const SizedBox(height: 2),
                            Text(_detalle,
                                textAlign: TextAlign.center,
                                maxLines: 2,
                                overflow: TextOverflow.ellipsis,
                                style: const TextStyle(fontSize: 13, color: Tema.textoSuave)),
                          ]),
                        ),
                      ),
                    ),
                  ]);
                }),
              ),
            ),
            const SizedBox(height: 12),
            SizedBox(
              height: 52,
              child: _sugerirPin
                  ? FilledButton.icon(
                      style: FilledButton.styleFrom(backgroundColor: Tema.acento, foregroundColor: Tema.fondo),
                      onPressed: () => _pin(),
                      icon: const Icon(Icons.dialpad),
                      label: const Text('Checar con mi PIN', style: TextStyle(fontSize: 16)),
                    )
                  : OutlinedButton.icon(
                      style: OutlinedButton.styleFrom(side: const BorderSide(color: Tema.bordeFuerte)),
                      onPressed: () => _pin(),
                      icon: const Icon(Icons.dialpad, color: Tema.texto),
                      label: const Text('Usar mi PIN', style: TextStyle(fontSize: 16, color: Tema.texto)),
                    ),
            ),
          ]),
        ),
      ),
    );
  }
}
