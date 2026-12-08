import 'dart:io';

import 'package:camera/camera.dart';
import 'package:flutter/material.dart';
import 'package:image/image.dart' as img;
import 'package:path/path.dart' as p;
import 'package:path_provider/path_provider.dart';

import '../config.dart';
import '../data/api_client.dart';
import '../face/face_analyzer.dart';
import '../face/recorte.dart';
import '../services/camara.dart';
import '../services/checada_service.dart';
import 'resultado_screen.dart';
import 'widgets/dos_paneles.dart';
import 'tema.dart';
import 'widgets/campo_numerico.dart';
import 'widgets/vista_camara.dart';

/// Número de empleado → nombre para confirmar → PIN → foto y registro.
/// Si el rostro se pareció a alguien pero no lo suficiente, llega con [numero] y [nombre] ya puestos
/// y [aviso] explica por qué se pide el PIN: así nadie checa a nombre de otro sólo por parecerse.
class PinScreen extends StatefulWidget {
  final String? numero;
  final String? nombre;
  final String? aviso;

  /// Llega aquí porque no pasó la prueba de vida con su rostro: la checada queda por revisar.
  final bool trasPruebaVida;

  const PinScreen({super.key, this.numero, this.nombre, this.aviso, this.trasPruebaVida = false});

  @override
  State<PinScreen> createState() => _PinScreenState();
}

class _PinScreenState extends State<PinScreen> {
  String _numero = '';
  String _pin = '';
  String? _nombre;
  String? _error;
  bool _enviando = false;

  bool get _enPin => _nombre != null;

  @override
  void initState() {
    super.initState();
    if (widget.numero != null && widget.nombre != null) {
      _numero = widget.numero!;
      _nombre = widget.nombre;
    }
    _verCamara();
  }

  @override
  void dispose() {
    Camara.instance.detenerStream();
    super.dispose();
  }

  /// Aquí no se reconoce a nadie: el stream sólo alimenta la vista previa para que se vea derecha.
  Future<void> _verCamara() async {
    var c = Camara.instance.controller;
    if (c == null || !c.value.isInitialized) {
      // Celular: si la cámara no quedó abierta, se abre aquí para la vista previa y la foto.
      try {
        c = await Camara.instance.abrir().timeout(const Duration(seconds: 8));
      } catch (_) {
        return;
      }
      if (mounted) setState(() {});
    }
    final listo = c;
    if (listo.value.isStreamingImages) return;
    try {
      await listo.startImageStream((im) => FaceAnalyzer.instance.alimentarVista(im, listo));
    } catch (_) {}
  }

  Future<void> _confirmarNumero() async {
    if (_numero.isEmpty) return;
    setState(() => _error = null);
    try {
      final e = await ApiClient.instance.get('/api/kiosco/empleados/$_numero') as Map<String, dynamic>;
      setState(() => _nombre = e['nombre'] as String);
    } on ApiError catch (e) {
      // Sin red no se puede mostrar el nombre: se deja continuar y el servidor valida el PIN al sincronizar.
      setState(() {
        if (e.sinConexion) {
          _nombre = 'Empleado $_numero';
        } else {
          _error = e.mensaje;
        }
      });
    }
  }

  Future<void> _checar() async {
    if (_enviando) return;
    if (_pin.length < 4) {
      setState(() => _error = 'Tu PIN tiene al menos 4 números.');
      return;
    }
    setState(() {
      _enviando = true;
      _error = null;
    });
    try {
      final XFile original;
      try {
        original = await _tomarFoto();
      } catch (e) {
        // Antes este error se perdía y la pantalla se quedaba igual, sin avisar nada.
        throw _FallaChecada('No se pudo tomar la foto de evidencia. Revisa el permiso de cámara e intenta de nuevo.', '$e');
      }
      final foto = await _fotoReducida(original);
      final r = await ChecadaService.instance.conPin(_numero, _pin, _nombre!, foto,
          trasPruebaVida: widget.trasPruebaVida);
      if (!mounted) return;
      await Navigator.of(context).pushReplacement(MaterialPageRoute(builder: (_) => ResultadoScreen(resultado: r)));
    } on ApiError catch (e) {
      if (!mounted) return;
      setState(() {
        _error = e.mensaje;
        _pin = '';
      });
      await _verCamara();
    } on _FallaChecada catch (e) {
      debugPrint('PIN: ${e.mensaje} · ${e.detalle}');
      if (!mounted) return;
      setState(() => _error = '${e.mensaje}\n(${e.detalle})');
      await _verCamara();
    } catch (e) {
      // Cualquier otra falla se muestra en pantalla: nunca se queda callada.
      debugPrint('PIN: error inesperado · $e');
      if (!mounted) return;
      setState(() => _error = 'No se pudo registrar la checada. Intenta de nuevo.\n($e)');
      await _verCamara();
    } finally {
      if (mounted) setState(() => _enviando = false);
    }
  }

  /// Foto de evidencia. En el celular la cámara se abre al entrar; si no quedó lista, se abre aquí.
  /// Algunos celulares fallan la primera foto justo después de detener el video: se reintenta una vez.
  static Future<XFile> _tomarFoto() async {
    const espera = Duration(seconds: 8);
    final c = Camara.instance.controller;
    if (c == null || !c.value.isInitialized) await Camara.instance.abrir().timeout(espera);
    try {
      return await Camara.instance.foto().timeout(espera);
    } catch (_) {
      await Future.delayed(const Duration(milliseconds: 400));
      return Camara.instance.foto().timeout(espera);
    }
  }

  static Future<File> _fotoReducida(XFile foto) async {
    final img.Image derecha;
    try {
      derecha = sinBordesNegros((await FaceAnalyzer.instance.enderezar(foto)).$1);
    } catch (_) {
      return File(foto.path);
    }
    final reducida = derecha.width >= derecha.height
        ? img.copyResize(derecha, width: Config.fotoLado)
        : img.copyResize(derecha, height: Config.fotoLado);
    final f = File(p.join((await getTemporaryDirectory()).path, 'pin_${DateTime.now().millisecondsSinceEpoch}.jpg'));
    await f.writeAsBytes(img.encodeJpg(reducida, quality: 80));
    return f;
  }

  @override
  Widget build(BuildContext context) {
    final c = Camara.instance.controller;
    final chico = MediaQuery.sizeOf(context).shortestSide < 600; // celular
    return Scaffold(
      body: SafeArea(
        child: Padding(
        padding: EdgeInsets.all(chico ? 12 : 24),
        child: DosPaneles(
          anchoLateral: 440,
          separacion: 24,
          flexPrincipal: 4,
          flexLateral: 6,
          anchoMaxVertical: 520,
          principal: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              OutlinedButton.icon(
                onPressed: () => Navigator.of(context).pop(),
                icon: const Icon(Icons.chevron_left, color: Tema.texto),
                label: const Text('Volver a la cámara', style: TextStyle(color: Tema.texto)),
              ),
              SizedBox(height: chico ? 8 : 16),
              Text('Checar con PIN', style: Tema.titulo.copyWith(fontSize: chico ? 26 : 44)),
              if (!chico) ...[
                const SizedBox(height: 8),
                const Text('La tablet tomará tu foto al confirmar. Recursos Humanos la revisa como evidencia de tu checada.',
                    style: Tema.subtitulo),
              ],
              SizedBox(height: chico ? 8 : 16),
              Expanded(
                child: Container(
                  decoration: Tema.tarjeta(radio: 24),
                  clipBehavior: Clip.antiAlias,
                  child: c != null && c.value.isInitialized
                      ? VistaCamara(controller: c)
                      : const Center(child: Icon(Icons.face, size: 120, color: Tema.borde)),
                ),
              ),
            ]),
          // Se desliza si no cabe (celular); en tablet se ve igual.
          lateral: SingleChildScrollView(child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
              Container(
                padding: EdgeInsets.all(chico ? 14 : 20),
                decoration: Tema.tarjeta(),
                child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                  if (widget.aviso != null && _enPin) ...[
                    Text(widget.aviso!, style: const TextStyle(fontSize: 14, color: Tema.textoSuave)),
                    const SizedBox(height: 10),
                  ],
                  if (!_enPin)
                    CampoNumerico(
                      key: const ValueKey('numero'),
                      etiqueta: 'Número de empleado',
                      valor: _numero,
                      maximo: 8,
                      pista: '0000',
                      alCambiar: (v) => setState(() => _numero = v),
                      alEnviar: _confirmarNumero,
                    )
                  else ...[
                    Row(children: [
                      Expanded(
                        child: Text(_nombre!,
                            style: const TextStyle(fontSize: 18, color: Tema.acento, fontWeight: FontWeight.w700)),
                      ),
                      TextButton(
                        onPressed: () => setState(() {
                          _nombre = null;
                          if (widget.numero != null) _numero = '';
                          _pin = '';
                          _error = null;
                        }),
                        child: const Text('No soy yo', style: TextStyle(color: Tema.textoSuave)),
                      ),
                    ]),
                    Text('Número $_numero', style: const TextStyle(fontSize: 13, color: Tema.textoTenue)),
                    const SizedBox(height: 12),
                    CampoNumerico(
                      key: const ValueKey('pin'),
                      etiqueta: 'Tu PIN',
                      valor: _pin,
                      maximo: 6,
                      oculto: true,
                      pista: '••••',
                      alCambiar: (v) => setState(() => _pin = v),
                      alEnviar: _checar,
                    ),
                  ],
                  if (_error != null) ...[
                    const SizedBox(height: 10),
                    Text(_error!, style: const TextStyle(color: Tema.error, fontSize: 15)),
                  ],
                ]),
              ),
              const SizedBox(height: 16),
              BotonPrincipal(
                texto: _enPin ? (_enviando ? 'Registrando…' : 'Checar') : 'Siguiente',
                alTocar: _enPin
                    ? (_pin.length >= 4 && !_enviando ? _checar : null)
                    : (_numero.isNotEmpty ? _confirmarNumero : null),
              ),
              const SizedBox(height: 16),
              const Text('¿Olvidaste tu PIN? Pídelo a Recursos Humanos',
                  textAlign: TextAlign.center, style: TextStyle(fontSize: 13, color: Tema.textoTenue)),
            ])),
        ),
      ),
      ),
    );
  }
}

/// Falla de la checada con PIN que se le explica al empleado (con el detalle técnico para RH).
class _FallaChecada implements Exception {
  _FallaChecada(this.mensaje, this.detalle);
  final String mensaje;
  final String detalle;
}
