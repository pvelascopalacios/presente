import 'dart:convert';
import 'dart:math' as math;

import 'package:camera/camera.dart';
import 'package:flutter/material.dart';

import '../config.dart';
import '../data/api_client.dart';
import '../face/face_analyzer.dart';
import '../face/face_embedder.dart';
import '../services/camara.dart';
import '../services/estado_kiosco.dart';
import '../services/sync_service.dart';
import 'widgets/dos_paneles.dart';
import 'tema.dart';
import 'widgets/campo_numerico.dart';
import 'widgets/vista_camara.dart';

/// Alta de rostro: código de RH (6 dígitos) → captura con un solo movimiento → envío de plantillas.
///
/// La captura es como Face ID: la cara va dentro de un círculo y la persona mueve la cabeza despacio
/// en círculo; las marcas del anillo se ponen verdes según hacia dónde mira. Mientras tanto la app
/// saca las plantillas del video (una de frente y una por cada cuarto del círculo), sin detener la cámara.
class EnrolamientoScreen extends StatefulWidget {
  const EnrolamientoScreen({super.key});

  @override
  State<EnrolamientoScreen> createState() => _EnrolamientoScreenState();
}

/// Marcas del anillo.
const _marcas = 24;

/// Proporción del anillo que hay que completar.
const _avanceMeta = 0.7;

/// Grados mínimos de giro de la cabeza para que cuente como "mirando hacia un lado".
const _giroMinimo = 6.0;

/// Si ya hay suficientes plantillas y pasa este tiempo, se termina aunque el anillo no esté completo.
const _tiempoMaximo = Duration(seconds: 15);

/// El alta necesita al servidor: la plantilla se guarda allá y de ahí baja a las demás tablets.
const _sinRedCodigo = 'No hay conexión a internet. Para registrar tu rostro se necesita internet: '
    'revisa el Wi-Fi o los datos y vuelve a intentarlo. Checar sí funciona sin internet.';

class _EnrolamientoScreenState extends State<EnrolamientoScreen> {
  String _codigo = '';
  Map<String, dynamic>? _info;
  String? _error;
  final List<Map<String, dynamic>> _plantillas = [];
  bool _procesando = false;
  bool _tomando = false;
  bool _enviando = false;
  bool _terminado = false;
  bool _verificando = false;

  /// La captura quedó lista pero no se pudo mandar por falta de internet: se conserva para reintentar.
  bool _sinRed = false;

  final Set<int> _marcasListas = {};
  final Set<int> _cuartosTomados = {};
  bool _frenteTomada = false;
  int _estables = 0;
  DateTime? _inicio;
  String _indicacion = 'Coloca tu cara dentro del círculo';
  String _pista = '';

  int get _minimo => (_info?['minPlantillas'] as int?) ?? 3;
  int get _maximo => (_info?['maxPlantillas'] as int?) ?? 5;
  double get _avance => _marcasListas.length / _marcas;

  @override
  void dispose() {
    FaceAnalyzer.instance.guardarCuadros = false;
    Camara.instance.detenerStream();
    super.dispose();
  }

  Future<void> _verificar() async {
    if (_codigo.length != 6 || _verificando) return;
    setState(() {
      _error = null;
      _verificando = true;
    });
    try {
      final info = await ApiClient.instance.post('/api/kiosco/enrolamiento/verificar', {'codigo': _codigo})
          as Map<String, dynamic>;
      EstadoKiosco.instance.conexion(true);
      if (!mounted) return;
      setState(() => _info = info);
      FaceAnalyzer.instance.guardarCuadros = true;
      await Camara.instance.controller!.startImageStream(_alCuadro);
    } on ApiError catch (e) {
      if (e.sinConexion) EstadoKiosco.instance.conexion(false);
      if (mounted) setState(() => _error = e.sinConexion ? _sinRedCodigo : e.mensaje);
    } catch (_) {
      if (mounted) setState(() => _error = 'No se pudo verificar el código. Intenta de nuevo.');
    } finally {
      if (mounted) setState(() => _verificando = false);
    }
  }

  Future<void> _alCuadro(CameraImage imagen) async {
    FaceAnalyzer.instance.alimentarVista(imagen, Camara.instance.controller!);
    if (_procesando || _tomando || _enviando || _terminado) return;
    _procesando = true;
    try {
      final entrada = FaceAnalyzer.instance.aInputImage(imagen, Camara.instance.controller!);
      if (entrada == null) return;
      final caras = await FaceAnalyzer.instance.detectarRapido(entrada);
      if (!mounted) return;

      if (caras.isEmpty) {
        _estables = 0;
        _mostrar('Coloca tu cara dentro del círculo', '');
        return;
      }
      if (caras.length > 1) {
        _estables = 0;
        _mostrar('Sólo una persona a la vez', '');
        return;
      }
      final cara = caras.first;
      final lado = imagen.width < imagen.height ? imagen.width : imagen.height;
      if (cara.boundingBox.width < lado * 0.22) {
        _estables = 0;
        _mostrar(_frenteTomada ? 'Mueve la cabeza despacio, en círculo' : 'Mira de frente a la cámara',
            'Acércate un poco');
        return;
      }

      final y = cara.headEulerAngleY ?? 0, x = cara.headEulerAngleX ?? 0;
      final magnitud = math.sqrt(y * y + x * x);
      _inicio ??= DateTime.now();

      // Como Face ID: el anillo arranca de inmediato y se llena hacia donde mira la persona
      // (en espejo, como se ve en pantalla). No hay pasos separados.
      if (magnitud >= _giroMinimo) {
        _estables = 0;
        final angulo = math.atan2(-x, -y); // 0 = derecha en pantalla, sentido horario
        final marca = ((angulo / (2 * math.pi)) * _marcas).round() % _marcas;
        for (var d = -2; d <= 2; d++) {
          _marcasListas.add((marca + d + _marcas) % _marcas);
        }
        final cuarto = ((marca + _marcas ~/ 8) % _marcas) ~/ (_marcas ~/ 4);
        if (magnitud >= 10 && !_cuartosTomados.contains(cuarto) && _plantillas.length < _maximo) {
          await _tomar(cuarto: cuarto);
        }
      } else if (!_frenteTomada && ++_estables >= 2) {
        // La de frente se toma en cuanto la persona mira derecho un instante (al empezar o al terminar el círculo).
        await _tomar(cuarto: null);
      }
      _mostrar('Mueve la cabeza despacio, en círculo', '');
      if (mounted) setState(() {});

      final vencido = DateTime.now().difference(_inicio!) > _tiempoMaximo;
      final completo = _avance >= _avanceMeta && _frenteTomada;
      if (_plantillas.length >= _minimo && (completo || vencido)) {
        await _enviar();
      } else if (_avance >= _avanceMeta && !_frenteTomada) {
        _mostrar('Ahora mira de frente a la cámara', '');
      }
    } catch (_) {
      _estables = 0;
    } finally {
      _procesando = false;
    }
  }

  /// Saca una plantilla del cuadro que se acaba de analizar (sin detener la cámara).
  Future<void> _tomar({required int? cuarto}) async {
    _tomando = true;
    try {
      final m = await FaceAnalyzer.instance.muestraDelUltimoCuadro();
      if (m == null) return;
      _plantillas.add({
        'embedding': base64Encode(FaceEmbedder.aBytes(m.vector)),
        'calidad': double.parse(m.calidad.toStringAsFixed(3)),
        'angulo': cuarto == null ? 'FRENTE' : const ['DERECHA', 'ABAJO', 'IZQUIERDA', 'ARRIBA'][cuarto],
      });
      if (cuarto == null) {
        _frenteTomada = true;
      } else {
        _cuartosTomados.add(cuarto);
      }
      _estables = 0;
      if (mounted) setState(() => _error = null);
    } finally {
      _tomando = false;
    }
  }

  void _mostrar(String indicacion, String pista) {
    if (!mounted || (indicacion == _indicacion && pista == _pista)) return;
    setState(() {
      _indicacion = indicacion;
      _pista = pista;
    });
  }

  Future<void> _enviar() async {
    setState(() {
      _enviando = true;
      _sinRed = false;
      _error = null;
    });
    await Camara.instance.detenerStream();
    try {
      await ApiClient.instance.post('/api/kiosco/enrolamiento', {
        'codigo': _codigo,
        'modelo': Config.modelo,
        'plantillas': _plantillas,
      });
      EstadoKiosco.instance.conexion(true);
      await SyncService.instance.refrescarPlantillas();
      if (!mounted) return;
      setState(() {
        _terminado = true;
        _marcasListas.addAll(List.generate(_marcas, (i) => i));
      });
    } on ApiError catch (e) {
      if (e.sinConexion) {
        // Sin internet la captura no se pierde: se queda lista y la persona solo toca Reintentar.
        EstadoKiosco.instance.conexion(false);
        if (mounted) setState(() => _sinRed = true);
        return;
      }
      // Se puede reintentar: se vuelve a empezar la captura.
      setState(() {
        _error = e.mensaje;
        _reiniciar();
      });
      FaceAnalyzer.instance.guardarCuadros = true;
      await Camara.instance.controller!.startImageStream(_alCuadro);
    } finally {
      if (mounted) setState(() => _enviando = false);
    }
  }

  /// Vuelve a mandar la captura que ya estaba lista (después de quedarse sin internet).
  Future<void> _reintentar() async {
    if (_enviando) return;
    await _enviar();
  }

  void _reiniciar() {
    _plantillas.clear();
    _marcasListas.clear();
    _cuartosTomados.clear();
    _frenteTomada = false;
    _estables = 0;
    _inicio = null;
  }

  @override
  Widget build(BuildContext context) {
    if (_info == null) return _pantallaCodigo();
    final c = Camara.instance.controller;
    final titulo = _terminado
        ? 'Listo, ya puedes checar con tu cara'
        : _enviando
            ? 'Guardando…'
            : _sinRed
                ? 'Sin conexión a internet'
                : _indicacion;
    final pista = _terminado
        ? 'Desde tu próxima checada sólo mira la cámara.'
        : _enviando
            ? ''
            : _sinRed
                ? 'Tu captura quedó lista. Conéctate y toca Reintentar; no tienes que repetir el giro.'
                : _pista;
    final chico = _chico;
    return Scaffold(
      body: SafeArea(
        child: Padding(
        padding: EdgeInsets.all(chico ? 12 : 24),
        child: DosPaneles(
          anchoLateral: chico ? 300 : 400,
          separacion: chico ? 12 : 24,
          flexPrincipal: 7,
          flexLateral: 4,
          anchoMaxVertical: 560,
          principal: Container(
            decoration: Tema.tarjeta(radio: 24),
            padding: EdgeInsets.all(chico ? 12 : 20),
            child: Column(children: [
              Expanded(
                child: LayoutBuilder(builder: (context, r) {
                  final d = math.min(r.maxWidth, r.maxHeight);
                  return Center(
                    child: SizedBox(
                      width: d,
                      height: d,
                      child: Stack(fit: StackFit.expand, children: [
                        Padding(
                          padding: EdgeInsets.all(d * 0.09),
                          child: ClipOval(
                            child: c != null && c.value.isInitialized
                                ? VistaCamara(controller: c, siempreLlenar: true)
                                : const ColoredBox(color: Tema.fondo),
                          ),
                        ),
                        CustomPaint(painter: _Anillo(_marcasListas, terminado: _terminado)),
                        if (_terminado)
                          const Center(child: Icon(Icons.check_circle, size: 96, color: Tema.acento)),
                        if (_sinRed && !_enviando)
                          const Center(child: Icon(Icons.wifi_off_rounded, size: 88, color: Tema.aviso)),
                      ]),
                    ),
                  );
                }),
              ),
              const SizedBox(height: 12),
              Text(titulo,
                  textAlign: TextAlign.center,
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                  style: TextStyle(fontSize: chico ? 20 : 26, fontWeight: FontWeight.w600)),
              const SizedBox(height: 4),
              // Alto fijo de dos renglones: el texto cambia seguido y así la cámara no brinca.
              SizedBox(
                height: chico ? 36 : 44,
                child: Text(
                  pista.isEmpty && !_terminado && _inicio != null ? '${(_avance * 100).round()} %' : pista,
                  textAlign: TextAlign.center,
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                  style: TextStyle(fontSize: chico ? 14 : 16, color: Tema.textoSuave),
                ),
              ),
            ]),
          ),
          // Se desliza si no cabe (celular); en tablet el botón queda abajo como siempre.
          lateral: LayoutBuilder(
            builder: (context, r) => SingleChildScrollView(
              child: ConstrainedBox(
                constraints: BoxConstraints(minHeight: r.maxHeight),
                child: IntrinsicHeight(
                  child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                    Container(
                      padding: EdgeInsets.all(chico ? 14 : 20),
                      decoration: Tema.tarjeta(),
                      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                        const Text('ALTA DE ROSTRO', style: Tema.etiqueta),
                        const SizedBox(height: 6),
                        Text(_info!['nombre'] as String,
                            style: TextStyle(fontSize: chico ? 20 : 26, fontWeight: FontWeight.w700)),
                        Text('No. ${_info!['numeroEmpleado']}', style: const TextStyle(fontSize: 15, color: Tema.textoTenue)),
                      ]),
                    ),
                    SizedBox(height: chico ? 10 : 16),
                    Container(
                      padding: EdgeInsets.all(chico ? 14 : 18),
                      decoration: Tema.tarjeta(),
                      child: Text(
                        'Tu cara no se guarda como foto: la tablet la convierte en una plantilla numérica cifrada. '
                        'Puedes pedir que se borre cuando quieras y checar con PIN.',
                        style: TextStyle(fontSize: chico ? 13 : 14, color: Tema.textoSuave, height: 1.5),
                      ),
                    ),
                    if (_sinRed) ...[
                      const SizedBox(height: 12),
                      const _AvisoSinRed(
                        'No hay conexión a internet. El rostro se guarda en el servidor, así que hace falta '
                        'internet para terminar el alta. Revisa el Wi-Fi o los datos y toca Reintentar.',
                      ),
                    ] else if (_error != null) ...[
                      const SizedBox(height: 12),
                      Text(_error!, style: const TextStyle(color: Tema.error, fontSize: 15)),
                    ],
                    const Spacer(),
                    if (_sinRed) ...[
                      const SizedBox(height: 12),
                      BotonPrincipal(texto: _enviando ? 'Reintentando…' : 'Reintentar', alTocar: _enviando ? null : _reintentar),
                    ],
                    const SizedBox(height: 12),
                    SizedBox(
                      height: 56,
                      child: OutlinedButton(
                        onPressed: () => Navigator.of(context).pop(),
                        child: Text(_terminado ? 'Volver a la cámara' : 'Cancelar alta'),
                      ),
                    ),
                  ]),
                ),
              ),
            ),
          ),
        ),
      ),
      ),
    );
  }

  bool get _chico => MediaQuery.sizeOf(context).shortestSide < 600;

  Widget _pantallaCodigo() => Scaffold(
        body: SafeArea(
          child: Padding(
          padding: EdgeInsets.all(_chico ? 16 : 48),
          child: DosPaneles(
            desplazable: true,
            anchoLateral: 420,
            separacion: _chico ? 20 : 40,
            flexPrincipal: 4,
            flexLateral: 5,
            anchoMaxVertical: 480,
            principal: Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisAlignment: MainAxisAlignment.center, children: [
                Text('Registra tu rostro', style: Tema.titulo.copyWith(fontSize: _chico ? 30 : 44)),
                const SizedBox(height: 12),
                Text('Pide a Recursos Humanos tu código de 6 dígitos. Antes debes haber firmado el acuerdo '
                    'eligiendo reconocimiento facial.', style: Tema.subtitulo.copyWith(fontSize: _chico ? 15 : 18)),
                if (_error == _sinRedCodigo) ...[
                  const SizedBox(height: 16),
                  const _AvisoSinRed(_sinRedCodigo),
                ] else if (_error != null) ...[
                  const SizedBox(height: 12),
                  Text(_error!, style: const TextStyle(color: Tema.error, fontSize: 16)),
                ],
                SizedBox(height: _chico ? 12 : 24),
                OutlinedButton(onPressed: () => Navigator.of(context).pop(), child: const Text('Cancelar')),
              ]),
            lateral: Container(
                padding: const EdgeInsets.all(20),
                decoration: Tema.tarjeta(),
                child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, mainAxisSize: MainAxisSize.min, children: [
                  CampoNumerico(
                    etiqueta: 'Código de 6 dígitos',
                    valor: _codigo,
                    maximo: 6,
                    pista: '000000',
                    alCambiar: (v) => setState(() => _codigo = v),
                    alEnviar: () {
                      if (_codigo.length == 6) _verificar();
                    },
                  ),
                  const SizedBox(height: 16),
                  BotonPrincipal(
                    texto: _verificando ? 'Verificando…' : 'Continuar',
                    alTocar: _codigo.length == 6 && !_verificando ? _verificar : null,
                  ),
                ]),
              ),
          ),
        ),
        ),
      );
}

/// Recuadro amarillo de "sin internet", para que no pase desapercibido como un texto chico.
class _AvisoSinRed extends StatelessWidget {
  const _AvisoSinRed(this.texto);
  final String texto;

  @override
  Widget build(BuildContext context) => Container(
        padding: const EdgeInsets.all(14),
        decoration: BoxDecoration(
          color: Tema.avisoFondo,
          borderRadius: BorderRadius.circular(14),
          border: Border.all(color: const Color(0x80FCD34D)),
        ),
        child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
          const Icon(Icons.wifi_off_rounded, color: Tema.aviso, size: 24),
          const SizedBox(width: 12),
          Expanded(
            child: Text(texto, style: const TextStyle(color: Tema.texto, fontSize: 15, height: 1.4)),
          ),
        ]),
      );
}

/// Anillo de marcas alrededor del círculo de la cámara; las marcas listas se pintan en verde.
class _Anillo extends CustomPainter {
  final Set<int> listas;
  final bool terminado;
  _Anillo(Set<int> listas, {required this.terminado}) : listas = Set.of(listas);

  @override
  void paint(Canvas canvas, Size size) {
    final centro = size.center(Offset.zero);
    final radio = size.shortestSide / 2;
    final interior = radio * 0.86, exterior = radio * 0.97;
    final lapiz = Paint()
      ..strokeWidth = math.max(4, radio * 0.035)
      ..strokeCap = StrokeCap.round;
    for (var i = 0; i < _marcas; i++) {
      final a = (i / _marcas) * 2 * math.pi;
      final dir = Offset(math.cos(a), math.sin(a));
      lapiz.color = terminado || listas.contains(i) ? Tema.acento : Tema.bordeFuerte;
      canvas.drawLine(centro + dir * interior, centro + dir * exterior, lapiz);
    }
  }

  @override
  bool shouldRepaint(_Anillo old) => old.terminado != terminado || old.listas.length != listas.length;
}
