import 'dart:convert';
import 'dart:io';
import 'dart:math' as math;
import 'dart:math' show Point;
import 'dart:typed_data';
import 'dart:ui' as ui;
import 'dart:ui' show Rect, Size;

import 'dart:async';

import 'package:camera/camera.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:google_mlkit_barcode_scanning/google_mlkit_barcode_scanning.dart';
import 'package:google_mlkit_face_detection/google_mlkit_face_detection.dart';
import 'package:image/image.dart' as img;
import 'package:path_provider/path_provider.dart';
import 'package:path/path.dart' as p;

import '../config.dart';
import 'anti_spoof.dart';
import '../data/gafetes_store.dart';
import '../data/plantillas_store.dart';
import 'face_embedder.dart';
import 'matcher.dart';
import 'recorte.dart';

/// Resultado de analizar una foto: vector del rostro, calidad, suplantación y foto de evidencia reducida.
class Analisis {
  final Float32List vector;
  final double calidad;
  final double? suplantacion;
  final File evidencia;
  final double anguloY;
  final double anguloX;

  /// null = la cara está completa y centrada; si no, qué debe hacer el empleado ("Centra tu cara en el óvalo").
  final String? encuadre;
  Analisis(this.vector, this.calidad, this.suplantacion, this.evidencia, this.anguloY, this.anguloX,
      {this.encuadre});
}

/// Plantilla sacada de un cuadro del video (alta de rostro).
class Muestra {
  final Float32List vector;
  final double calidad;
  final double anguloY;
  final double anguloX;
  Muestra(this.vector, this.calidad, this.anguloY, this.anguloX);
}

/// Detección en el stream de la cámara (rápida) y análisis de la foto tomada (precisa).
class FaceAnalyzer {
  FaceAnalyzer._();
  static final FaceAnalyzer instance = FaceAnalyzer._();

  final FaceDetector _rapido = FaceDetector(options: FaceDetectorOptions(
    performanceMode: FaceDetectorMode.fast,
    enableClassification: false,
    minFaceSize: 0.2,
  ));

  /// Prueba de vida: rápido, pero con ojos abiertos/cerrados y sonrisa.
  final FaceDetector _gestos = FaceDetector(options: FaceDetectorOptions(
    performanceMode: FaceDetectorMode.fast,
    enableClassification: true,
    minFaceSize: 0.2,
  ));

  final FaceDetector _preciso = FaceDetector(options: FaceDetectorOptions(
    performanceMode: FaceDetectorMode.accurate,
    enableClassification: true,
    enableLandmarks: true,
    minFaceSize: 0.15,
  ));

  /// Gafetes: solo QR (más rápido que buscar todos los formatos).
  final BarcodeScanner _qr = BarcodeScanner(formats: [BarcodeFormat.qrCode]);

  /// Busca un gafete de Presente en el cuadro (mismo InputImage que la detección de rostro).
  /// Otros QR (menús, facturas…) se ignoran.
  Future<String?> leerGafete(InputImage imagen) async {
    for (final b in await _qr.processImage(imagen)) {
      final v = b.rawValue?.trim();
      if (GafetesStore.esGafete(v)) return v;
    }
    return null;
  }

  /// Checada con gafete: foto del momento (el último cuadro del video, requiere [guardarCuadros]) y, si en ella
  /// se ve una sola cara y el empleado tiene rostro en este equipo, qué tanto se parece a él.
  Future<(File, double?)> evidenciaGafete(int empleadoId) async {
    final nv21 = _ultimoNv21;
    if (nv21 == null) throw StateError('La cámara no está lista. Intenta de nuevo.');
    final w = _ultimoAncho, h = _ultimoAlto, fila = _ultimoFila, giro = _ultimoGiro;
    final imagen = _nv21AImagen(nv21, w, h, fila, giro);
    double? similitud;
    final rot = InputImageRotationValue.fromRawValue(giro);
    final propias = PlantillasStore.instance.todas.where((x) => x.empleadoId == empleadoId).toList();
    if (rot != null && propias.isNotEmpty && FaceEmbedder.instance.listo) {
      try {
        final caras = await _preciso.processImage(InputImage.fromBytes(
          bytes: nv21,
          metadata: InputImageMetadata(size: Size(w.toDouble(), h.toDouble()), rotation: rot,
              format: InputImageFormat.nv21, bytesPerRow: fila),
        ));
        if (caras.length == 1) {
          final v = FaceEmbedder.instance.calcular(_alinear(imagen, caras.first));
          similitud = FaceMatcher.mejor(v, propias)?.similitud;
        }
      } catch (_) {
        // La comparación es un extra: sin ella la checada se registra igual.
      }
    }
    return (await _evidencia(imagen), similitud);
  }

  static const _orientaciones = {
    DeviceOrientation.portraitUp: 0,
    DeviceOrientation.landscapeLeft: 90,
    DeviceOrientation.portraitDown: 180,
    DeviceOrientation.landscapeRight: 270,
  };

  /// ¿Cuántos grados (sentido horario) hay que girar los cuadros de la cámara para que la cara quede derecha?
  ///
  /// Lo normal es calcularlo con la orientación del sensor y del equipo, pero algunos equipos (y el emulador)
  /// reportan mal una o ambas. Por eso la app no confía en el dato: lo comprueba con la detección misma.
  /// - Usa el giro bueno conocido ([_giroBueno]); al inicio, el calculado.
  /// - Si pasan [_cuadrosSinRostro] cuadros sin ver una cara, intercala cuadros de prueba con los otros 3 giros.
  /// - Si un giro de prueba ve una cara [_cuadrosParaConfirmar] veces seguidas, ese pasa a ser el bueno y se guarda.
  /// Así se corrige solo si el equipo se gira o si el giro guardado deja de servir; nunca se queda trabado.
  int? _giroBueno;
  bool _giroConfiable = false;
  int _giroActual = 0;
  int _sinRostro = 0;
  int _cuadro = 0;
  int? _candidato;
  int _seguidos = 0;
  int _alterno = 0;
  static const _cuadrosSinRostro = 6;
  static const _cuadrosParaConfirmar = 3;

  static const _almacen = FlutterSecureStorage(aOptions: AndroidOptions(encryptedSharedPreferences: true));
  /// Un giro comprobado por cada posición de la tablet (vertical, horizontal, y de cabeza en cada una).
  /// Antes se guardaba uno solo para todo: al girar la tablet quedaba mal hasta volver a calibrarse.
  static const _kGiros = 'giros_camara_v2';
  static const _kGiroViejo = 'giro_camara';
  /// Giro extra, solo de la imagen en pantalla, que el técnico pone con «Girar 90°» en cada posición.
  /// Va aparte del giro de detección: hay equipos (y el emulador) cuya vista previa viene girada distinto
  /// a los cuadros que se analizan; si el botón moviera también la detección, la autocorrección lo regresaría.
  static const _kGirosVista = 'giros_vista_v1';

  /// Posición actual → giro comprobado en esa posición.
  final Map<String, int> _calibracion = {};

  /// Posición actual → giro manual de la imagen en pantalla (0, 90, 180 o 270).
  final Map<String, int> _giroVista = {};
  String? _posicion;
  int? _calculadoPos;

  /// Cuánto hay que girar (sentido horario, en grados) la vista nativa de la cámara para verla derecha.
  /// En equipos que reportan bien su cámara es 0; solo cambia en equipos (o el emulador) que la reportan girada.
  /// La vista nativa la dibuja el sistema con la GPU: es fluida, a diferencia de convertir cada cuadro en Dart.
  final ValueNotifier<int> ajusteVista = ValueNotifier(0);

  void _publicarAjuste() {
    final b = _giroBueno, c = _calculadoPos;
    if (b == null || c == null) return;
    final e = (b - c) % 360;
    // La vista frontal va en espejo, y en espejo un giro a la derecha se ve a la izquierda.
    final automatico = _frontal ? (360 - e) % 360 : e;
    final manual = _posicion == null ? 0 : (_giroVista[_posicion] ?? 0);
    ajusteVista.value = (automatico + manual) % 360;
  }

  Future<void> cargarCalibracion() async {
    try {
      final txt = await _almacen.read(key: _kGiros);
      if (txt != null) {
        final mapa = jsonDecode(txt) as Map<String, dynamic>;
        mapa.forEach((k, v) {
          if (v is int && v % 90 == 0) _calibracion[k] = v % 360;
        });
      }
      final vista = await _almacen.read(key: _kGirosVista);
      if (vista != null) {
        final mapa = jsonDecode(vista) as Map<String, dynamic>;
        mapa.forEach((k, v) {
          if (v is int && v % 90 == 0) _giroVista[k] = v % 360;
        });
      }
      // El giro único de versiones anteriores ya no se usa (no sabía en qué posición se midió).
      unawaited(_almacen.delete(key: _kGiroViejo).catchError((_) {}));
    } catch (_) {}
  }

  /// Posición de la tablet: horizontal o vertical (según la pantalla) y hacia dónde dice el equipo que apunta.
  /// Aunque un equipo reporte mal su orientación, la reporta igual cada vez que está en la misma posición,
  /// así que sirve como llave para recordar el giro de cada una.
  String _posicionActual(CameraController controller) {
    final vistas = ui.PlatformDispatcher.instance.views;
    final tam = vistas.isEmpty ? Size.zero : vistas.first.physicalSize;
    final forma = tam.width > tam.height ? 'h' : 'v';
    return '$forma-${controller.value.deviceOrientation.name}';
  }

  /// Al cambiar de posición se toma el giro recordado para la nueva (o el calculado, para comprobarlo).
  void _revisarPosicion(CameraController controller) {
    final pos = _posicionActual(controller);
    if (pos == _posicion) return;
    _posicion = pos;
    final recordado = _calibracion[pos];
    _calculadoPos = _giroCalculado(controller);
    _giroBueno = recordado ?? _calculadoPos;
    _giroConfiable = recordado != null;
    _sinRostro = 0;
    _seguidos = 0;
    _candidato = null;
    _alterno = 0;
    _confirmacionInicial = 0;
    _publicarAjuste();
  }

  /// Ajuste técnico: gira 90° más la imagen en pantalla en la posición actual y lo guarda.
  /// Solo mueve lo que se ve: la detección sigue con su autocorrección, así que nada lo regresa.
  void girarManual() {
    final pos = _posicion;
    if (pos == null) return;
    _giroVista[pos] = ((_giroVista[pos] ?? 0) + 90) % 360;
    _guardarGirosVista();
    _publicarAjuste();
  }

  void _guardarGirosVista() {
    unawaited(_almacen.write(key: _kGirosVista, value: jsonEncode(_giroVista)).catchError((_) {}));
  }

  /// Olvida los giros de la posición actual (detección e imagen): se vuelven a calcular y comprobar solos.
  void recalibrarPosicion() {
    final pos = _posicion;
    if (pos == null) return;
    _calibracion.remove(pos);
    unawaited(_almacen.write(key: _kGiros, value: jsonEncode(_calibracion)).catchError((_) {}));
    if (_giroVista.remove(pos) != null) _guardarGirosVista();
    _posicion = null; // el siguiente cuadro vuelve a tomar la posición desde cero
  }

  /// Giro calculado con lo que reporta el equipo (sólo como primera suposición).
  int _giroCalculado(CameraController controller) {
    final sensor = controller.description.sensorOrientation;
    final compensacion = _orientaciones[controller.value.deviceOrientation] ?? 0;
    _frontal = controller.description.lensDirection == CameraLensDirection.front;
    return _frontal ? (sensor + compensacion) % 360 : (sensor - compensacion + 360) % 360;
  }

  /// Giro para el cuadro que se va a analizar: el bueno, o de vez en cuando uno de prueba.
  int _elegirGiro(CameraController controller) {
    _revisarPosicion(controller);
    final bueno = _giroBueno ??= _giroCalculado(controller);
    _cuadro++;
    if (_sinRostro < _cuadrosSinRostro || _cuadro.isEven) return bueno;
    // Cuadro de prueba: si un candidato ya vio cara, se insiste con él; si no, se pasa al siguiente.
    if (_seguidos == 0 || _candidato == null) {
      _alterno = _alterno % 3 + 1; // 1, 2, 3 → +90, +180, +270
      _candidato = (bueno + 90 * _alterno) % 360;
    }
    return _candidato!;
  }

  void _guardarGiro(int g) {
    _giroBueno = g;
    _giroConfiable = true;
    _sinRostro = 0;
    _seguidos = 0;
    _candidato = null;
    final pos = _posicion;
    if (pos != null) {
      _calibracion[pos] = g;
      unawaited(_almacen.write(key: _kGiros, value: jsonEncode(_calibracion)).catchError((_) {}));
    }
    _publicarAjuste();
  }

  void _limpiarVista() {
    final anterior = cuadroVista.value;
    if (anterior == null) return;
    cuadroVista.value = null;
    anterior.dispose();
  }

  /// Alimenta la vista previa con cada cuadro de la cámara (llamar al inicio del callback del stream).
  void alimentarVista(CameraImage imagen, CameraController controller) {
    _frontal = controller.description.lensDirection == CameraLensDirection.front;
    // Solo sigue la posición del equipo: la vista la dibuja el sistema (ver [ajusteVista]).
    _revisarPosicion(controller);
  }

  /// Vista previa propia: solo se usa cuando la cámara reporta mal su orientación (ajuste ≠ 0).
  /// Se dibuja a partir de los mismos cuadros que analiza ML Kit, con el mismo giro y en espejo,
  /// así la cara siempre aparece derecha y en el mismo lugar donde se detecta.
  final ValueNotifier<ui.Image?> cuadroVista = ValueNotifier(null);
  bool _generandoVista = false;

  /// Estado de la detección (lo muestra el panel técnico).
  final ValueNotifier<String> diagnostico = ValueNotifier('Esperando cámara…');

  /// Resultado del último intento de reconocimiento (lo muestra el panel técnico).
  final ValueNotifier<String> ultimoIntento = ValueNotifier('Sin intentos todavía');

  /// Convierte un cuadro de la cámara en InputImage para ML Kit.
  /// Acepta NV21 (1 plano) y YUV_420_888 (3 planos, lo que entregan algunos equipos y el emulador).
  InputImage? aInputImage(CameraImage imagen, CameraController controller) {
    final sensor = controller.description.sensorOrientation;
    final grados = _elegirGiro(controller);
    _giroActual = grados;
    final rot = InputImageRotationValue.fromRawValue(grados);

    Uint8List bytes;
    int bytesPorRenglon;
    if (imagen.planes.length == 1) {
      bytes = imagen.planes.first.bytes;
      bytesPorRenglon = imagen.planes.first.bytesPerRow;
    } else if (imagen.planes.length == 3) {
      bytes = _yuvANv21(imagen);
      bytesPorRenglon = imagen.width;
    } else {
      _diag(imagen, grados, 'formato no soportado');
      return null;
    }
    if (rot == null) return null;
    if (guardarCuadros) {
      _ultimoNv21 = imagen.planes.length == 1 ? Uint8List.fromList(bytes) : bytes;
      _ultimoAncho = imagen.width;
      _ultimoAlto = imagen.height;
      _ultimoFila = bytesPorRenglon;
      _ultimoGiro = grados;
      _guardarSiEsMasNitido();
    }
    _ultimoCuadro = '${imagen.format.group.name} ${imagen.planes.length}p ${imagen.width}x${imagen.height} '
        'sensor=$sensor disp=${controller.value.deviceOrientation.name} rot=$grados';
    return InputImage.fromBytes(
      bytes: bytes,
      metadata: InputImageMetadata(
        size: Size(imagen.width.toDouble(), imagen.height.toDouble()),
        rotation: rot,
        format: InputImageFormat.nv21,
        bytesPerRow: bytesPorRenglon,
      ),
    );
  }

  String _ultimoCuadro = '';

  /// Con esto activo se conserva una copia del último cuadro analizado (lo usa el alta de rostro
  /// para sacar plantillas del video sin detener la cámara).
  bool guardarCuadros = false;
  Uint8List? _ultimoNv21;
  int _ultimoAncho = 0, _ultimoAlto = 0, _ultimoFila = 0, _ultimoGiro = 0;

  /// El cuadro más nítido de los últimos instantes: la foto de evidencia sale de ahí y no de un cuadro movido.
  Uint8List? _mejorNv21;
  int _mejorAncho = 0, _mejorAlto = 0, _mejorFila = 0, _mejorGiro = 0;
  double _mejorNitidez = -1;
  DateTime _mejorEn = DateTime.fromMillisecondsSinceEpoch(0);
  static const _ventanaNitidez = Duration(milliseconds: 400);

  void _guardarSiEsMasNitido() {
    final b = _ultimoNv21!;
    final nitidez = _nitidez(b, _ultimoAncho, _ultimoAlto, _ultimoFila);
    final ahora = DateTime.now();
    final vencido = ahora.difference(_mejorEn) > _ventanaNitidez;
    if (vencido || nitidez >= _mejorNitidez || _mejorGiro != _ultimoGiro) {
      _mejorNv21 = b;
      _mejorAncho = _ultimoAncho;
      _mejorAlto = _ultimoAlto;
      _mejorFila = _ultimoFila;
      _mejorGiro = _ultimoGiro;
      _mejorNitidez = nitidez;
      _mejorEn = ahora;
    }
  }

  /// Nitidez del centro del cuadro: varianza del laplaciano sobre la luz (plano Y), muestreando cada 4 px.
  /// Un cuadro movido o desenfocado da un número bajo. Es barato: unas miles de operaciones por cuadro.
  static double _nitidez(Uint8List y, int w, int h, int fila) {
    const paso = 4;
    var suma = 0.0, suma2 = 0.0;
    var n = 0;
    for (var j = h ~/ 4; j < h * 3 ~/ 4; j += paso) {
      final r = j * fila;
      for (var i = w ~/ 4; i < w * 3 ~/ 4; i += paso) {
        final k = r + i;
        final l = 4 * y[k] - y[k - 1] - y[k + 1] - y[k - fila] - y[k + fila];
        suma += l;
        suma2 += l * l;
        n++;
      }
    }
    if (n == 0) return 0;
    final media = suma / n;
    return suma2 / n - media * media;
  }

  /// Revisa que la cara quede completa y centrada en el cuadro ya derecho ([ancho]×[alto]).
  /// Regresa null si está bien; si no, la indicación para el empleado.
  static String? revisarEncuadre(Rect caja, double ancho, double alto) {
    final m = ancho * 0.02;
    final cx = caja.center.dx / ancho, cy = caja.center.dy / alto;
    // Cara cortada abajo o muy abajo en la imagen: la tablet está más abajo que la cara, apuntando hacia arriba.
    if (caja.bottom > alto - m || cy > 0.62) return 'Sube la tablet a la altura de tu cara';
    if (caja.top < m || caja.left < m || caja.right > ancho - m || cx < 0.2 || cx > 0.8) {
      return 'Centra tu cara en el óvalo';
    }
    return null;
  }

  /// Ancho y alto del cuadro ya derecho, según el giro con que se analiza.
  Size tamanoDerecho(int ancho, int alto) =>
      _giroActual == 90 || _giroActual == 270 ? Size(alto.toDouble(), ancho.toDouble()) : Size(ancho.toDouble(), alto.toDouble());
  bool _frontal = true;

  void _diag(CameraImage imagen, int grados, String nota) {
    if (!kDebugMode) return;
    diagnostico.value = '${imagen.format.group.name} ${imagen.planes.length}p ${imagen.width}x${imagen.height} rot=$grados · $nota';
  }

  /// YUV_420_888 → NV21 (Y completo y luego V/U intercalados), respetando rowStride y pixelStride.
  Uint8List _yuvANv21(CameraImage imagen) {
    final w = imagen.width, h = imagen.height;
    final y = imagen.planes[0], u = imagen.planes[1], v = imagen.planes[2];
    final salida = Uint8List(w * h + 2 * (w ~/ 2) * (h ~/ 2));
    var i = 0;
    for (var r = 0; r < h; r++) {
      salida.setRange(i, i + w, y.bytes, r * y.bytesPerRow);
      i += w;
    }
    final pu = u.bytesPerPixel ?? 1, pv = v.bytesPerPixel ?? 1;
    for (var r = 0; r < h ~/ 2; r++) {
      for (var c = 0; c < w ~/ 2; c++) {
        salida[i++] = v.bytes[r * v.bytesPerRow + c * pv];
        salida[i++] = u.bytes[r * u.bytesPerRow + c * pu];
      }
    }
    return salida;
  }

  /// Detección rápida en el stream, con la autocorrección de giro descrita arriba.
  /// Sólo regresa rostros vistos con el giro bueno (los cuadros de prueba no mueven el óvalo).
  Future<List<Face>> detectarRapido(InputImage imagen) async {
    final g = _giroActual;
    final caras = await _rapido.processImage(imagen);
    List<Face> resultado = const [];
    if (g == _giroBueno) {
      if (caras.isNotEmpty) {
        _sinRostro = 0;
        _seguidos = 0;
        _candidato = null;
        if (!_giroConfiable && ++_confirmacionInicial >= _cuadrosParaConfirmar) _guardarGiro(g);
        resultado = caras;
      } else {
        _sinRostro++;
        _confirmacionInicial = 0;
      }
    } else if (g == _candidato) {
      if (caras.isNotEmpty) {
        if (++_seguidos >= _cuadrosParaConfirmar) {
          _guardarGiro(g);
          resultado = caras;
        }
      } else {
        _seguidos = 0;
      }
    }
    // Se actualiza siempre: lo muestra el panel técnico de la tablet.
    diagnostico.value = 'Giro ${_giroBueno ?? '-'}°${_giroConfiable ? ' ✓' : ''}'
        '${g != _giroBueno ? ' (probando $g°)' : ''} · caras en el último cuadro: ${caras.length}';
    return resultado;
  }

  int _confirmacionInicial = 0;

  /// Detección para la prueba de vida (parpadeo, giro, sonrisa). No toca la autocorrección del giro.
  Future<List<Face>> detectarGestos(InputImage imagen) => _gestos.processImage(imagen);

  /// Convierte el cuadro a una imagen RGBA a la mitad de resolución, girada [grados] (sentido horario)
  /// y en espejo si es la cámara frontal, y la publica en [cuadroVista].
  void _actualizarVista(CameraImage im, int grados) {
    if (_generandoVista) return;
    _generandoVista = true;
    try {
      const paso = 2;
      final w = im.width, h = im.height;
      final sw = w ~/ paso, sh = h ~/ paso;
      final girado = grados == 90 || grados == 270;
      final dw = girado ? sh : sw, dh = girado ? sw : sh;
      final rgba = Uint8List(dw * dh * 4);

      final yP = im.planes[0];
      final unPlano = im.planes.length == 1;
      final yBytes = yP.bytes, yFila = yP.bytesPerRow;
      final uBytes = unPlano ? yBytes : im.planes[1].bytes;
      final vBytes = unPlano ? yBytes : im.planes[2].bytes;
      final uFila = unPlano ? yFila : im.planes[1].bytesPerRow;
      final vFila = unPlano ? yFila : im.planes[2].bytesPerRow;
      final uPix = unPlano ? 2 : (im.planes[1].bytesPerPixel ?? 1);
      final vPix = unPlano ? 2 : (im.planes[2].bytesPerPixel ?? 1);
      final base = unPlano ? yFila * h : 0; // NV21: VU intercalado después de Y

      for (var j = 0; j < sh; j++) {
        final y0 = j * paso;
        for (var i = 0; i < sw; i++) {
          final x0 = i * paso;
          final yv = yBytes[y0 * yFila + x0];
          final int u, v;
          if (unPlano) {
            final k = base + (y0 >> 1) * yFila + (x0 >> 1) * 2;
            v = vBytes[k];
            u = uBytes[k + 1];
          } else {
            u = uBytes[(y0 >> 1) * uFila + (x0 >> 1) * uPix];
            v = vBytes[(y0 >> 1) * vFila + (x0 >> 1) * vPix];
          }
          final du = u - 128, dv = v - 128;
          final r = (yv + ((1436 * dv) >> 10)).clamp(0, 255).toInt();
          final g = (yv - ((352 * du + 731 * dv) >> 10)).clamp(0, 255).toInt();
          final b = (yv + ((1815 * du) >> 10)).clamp(0, 255).toInt();

          int dx, dy;
          switch (grados) {
            case 90:
              dx = sh - 1 - j;
              dy = i;
              break;
            case 180:
              dx = sw - 1 - i;
              dy = sh - 1 - j;
              break;
            case 270:
              dx = j;
              dy = sw - 1 - i;
              break;
            default:
              dx = i;
              dy = j;
          }
          if (_frontal) dx = dw - 1 - dx;
          final o = (dy * dw + dx) * 4;
          rgba[o] = r;
          rgba[o + 1] = g;
          rgba[o + 2] = b;
          rgba[o + 3] = 255;
        }
      }
      ui.decodeImageFromPixels(rgba, dw, dh, ui.PixelFormat.rgba8888, (imagen) {
        final anterior = cuadroVista.value;
        cuadroVista.value = imagen;
        anterior?.dispose();
        _generandoVista = false;
      });
    } catch (_) {
      _generandoVista = false;
    }
  }

  /// Saca una plantilla del último cuadro analizado (requiere [guardarCuadros]).
  /// Regresa null si en ese cuadro no hay exactamente un rostro claro.
  Future<Muestra?> muestraDelUltimoCuadro() async {
    final nv21 = _ultimoNv21;
    if (nv21 == null) return null;
    final w = _ultimoAncho, h = _ultimoAlto, fila = _ultimoFila, giro = _ultimoGiro;
    final rot = InputImageRotationValue.fromRawValue(giro);
    if (rot == null) return null;
    final caras = await _preciso.processImage(InputImage.fromBytes(
      bytes: nv21,
      metadata: InputImageMetadata(size: Size(w.toDouble(), h.toDouble()), rotation: rot,
          format: InputImageFormat.nv21, bytesPerRow: fila),
    ));
    if (caras.length != 1) return null;
    final cara = caras.first;
    final imagen = _nv21AImagen(nv21, w, h, fila, giro);
    final recorte = _alinear(imagen, cara);
    final vector = FaceEmbedder.instance.calcular(recorte);
    final caja = cara.boundingBox;
    final tam = (caja.width / imagen.width).clamp(0.0, 0.6) / 0.6;
    final frente = 1 - ((cara.headEulerAngleY ?? 0).abs() / 45).clamp(0.0, 1.0);
    final calidad = (0.5 * tam + 0.5 * frente).clamp(0.0, 1.0).toDouble();
    return Muestra(vector, calidad, cara.headEulerAngleY ?? 0, cara.headEulerAngleX ?? 0);
  }

  /// NV21 → imagen RGB derecha (girada [grados] en sentido horario), en las mismas coordenadas que ML Kit.
  img.Image _nv21AImagen(Uint8List b, int w, int h, int fila, int grados) {
    final girado = grados == 90 || grados == 270;
    final dw = girado ? h : w, dh = girado ? w : h;
    final salida = img.Image(width: dw, height: dh);
    final base = fila * h;
    for (var j = 0; j < h; j++) {
      for (var i = 0; i < w; i++) {
        final yv = b[j * fila + i];
        final k = base + (j >> 1) * fila + (i >> 1) * 2;
        final dv = b[k] - 128, du = b[k + 1] - 128;
        final r = (yv + ((1436 * dv) >> 10)).clamp(0, 255).toInt();
        final g = (yv - ((352 * du + 731 * dv) >> 10)).clamp(0, 255).toInt();
        final bl = (yv + ((1815 * du) >> 10)).clamp(0, 255).toInt();
        int dx, dy;
        switch (grados) {
          case 90:
            dx = h - 1 - j;
            dy = i;
            break;
          case 180:
            dx = w - 1 - i;
            dy = h - 1 - j;
            break;
          case 270:
            dx = j;
            dy = w - 1 - i;
            break;
          default:
            dx = i;
            dy = j;
        }
        salida.setPixelRgb(dx, dy, r, g, bl);
      }
    }
    return salida;
  }

  /// Lee la foto y la deja derecha. Algunos equipos (y el emulador) la guardan girada sin decirlo
  /// en el EXIF: si no se ve rostro, se prueba girada 90, 270 y 180 grados con el detector preciso.
  /// Regresa la imagen derecha y los rostros encontrados (vacío si no hubo ninguno).
  Future<(img.Image, List<Face>)> enderezar(XFile foto) async {
    final original = img.decodeJpg(await File(foto.path).readAsBytes());
    if (original == null) throw StateError('No se pudo leer la foto.');
    final imagen = img.bakeOrientation(original); // mismas coordenadas que ML Kit
    var caras = await _preciso.processImage(InputImage.fromFilePath(foto.path));
    if (caras.isNotEmpty) return (imagen, caras);
    final dir = await getTemporaryDirectory();
    for (final grados in const [90, 270, 180]) {
      final girada = img.copyRotate(imagen, angle: grados);
      final f = File(p.join(dir.path, 'giro_$grados.jpg'));
      await f.writeAsBytes(img.encodeJpg(girada, quality: 90));
      caras = await _preciso.processImage(InputImage.fromFilePath(f.path));
      if (caras.isNotEmpty) return (girada, caras);
    }
    return (imagen, <Face>[]);
  }

  /// Reconocimiento rápido: analiza el último cuadro del video (requiere [guardarCuadros]) sin detener la cámara
  /// ni tomar foto. Es el mismo camino con el que se registró el rostro, así las plantillas se comparan
  /// contra imágenes del mismo tipo (más similitud) y la respuesta tarda una fracción de segundo.
  /// Regresa null si en ese cuadro no hay exactamente una cara (la pantalla vuelve a intentar sola).
  Future<Analisis?> analizarUltimoCuadro() async {
    final ultimo = _ultimoNv21;
    if (ultimo == null) return null;
    final ultimoCuadro = (ultimo, _ultimoAncho, _ultimoAlto, _ultimoFila, _ultimoGiro);
    // Primero el cuadro más nítido de los últimos instantes; si ahí la cara no sirve, el último.
    final mejor = _mejorNv21;
    final reciente = mejor != null && !identical(mejor, ultimo) &&
        DateTime.now().difference(_mejorEn) <= _ventanaNitidez && _mejorGiro == _ultimoGiro;
    Analisis? primero;
    if (reciente) {
      primero = await _analizarCuadro((mejor, _mejorAncho, _mejorAlto, _mejorFila, _mejorGiro));
      if (primero != null && primero.encuadre == null) return primero;
    }
    return await _analizarCuadro(ultimoCuadro) ?? primero;
  }

  Future<Analisis?> _analizarCuadro((Uint8List, int, int, int, int) c) async {
    final (nv21, w, h, fila, giro) = c;
    final rot = InputImageRotationValue.fromRawValue(giro);
    if (rot == null) return null;
    final caras = await _preciso.processImage(InputImage.fromBytes(
      bytes: nv21,
      metadata: InputImageMetadata(size: Size(w.toDouble(), h.toDouble()), rotation: rot,
          format: InputImageFormat.nv21, bytesPerRow: fila),
    ));
    if (caras.isEmpty) return null;
    if (caras.length > 1) throw StateError('Hay más de una persona frente a la cámara.');
    final cara = caras.first;
    final imagen = _nv21AImagen(nv21, w, h, fila, giro);
    final caja = cara.boundingBox;
    final vector = FaceEmbedder.instance.calcular(_alinear(imagen, cara));
    final suplantacion = AntiSpoof.instance.probabilidadSuplantacion(imagen, caja);
    final tam = (caja.width / imagen.width).clamp(0.0, 0.6) / 0.6;
    final frente = 1 - ((cara.headEulerAngleY ?? 0).abs() / 45).clamp(0.0, 1.0);
    final calidad = (0.5 * tam + 0.5 * frente).clamp(0.0, 1.0).toDouble();
    final encuadre = revisarEncuadre(caja, imagen.width.toDouble(), imagen.height.toDouble());
    final evidencia = await _evidencia(imagen, cara: caja);
    return Analisis(vector, calidad, suplantacion, evidencia, cara.headEulerAngleY ?? 0, cara.headEulerAngleX ?? 0,
        encuadre: encuadre);
  }

  /// Analiza la foto tomada con takePicture(): un solo rostro, recorte, vector y evidencia.
  /// Lanza [StateError] con un mensaje para el empleado si la foto no sirve.
  Future<Analisis> analizarFoto(XFile foto) async {
    final (imagen, caras) = await enderezar(foto);
    if (caras.isEmpty) throw StateError('No se ve un rostro. Acércate a la cámara.');
    if (caras.length > 1) throw StateError('Hay más de una persona frente a la cámara.');
    final cara = caras.first;

    final caja = cara.boundingBox;
    final recorte = _alinear(imagen, cara);
    final vector = FaceEmbedder.instance.calcular(recorte);
    final suplantacion = AntiSpoof.instance.probabilidadSuplantacion(imagen, caja);

    // Calidad simple: tamaño del rostro en la foto y qué tan de frente está.
    final tam = (caja.width / imagen.width).clamp(0.0, 0.6) / 0.6;
    final frente = 1 - ((cara.headEulerAngleY ?? 0).abs() / 45).clamp(0.0, 1.0);
    final calidad = (0.5 * tam + 0.5 * frente).clamp(0.0, 1.0);

    final evidencia = await _evidencia(imagen, cara: caja);
    return Analisis(vector, calidad, suplantacion, evidencia, cara.headEulerAngleY ?? 0, cara.headEulerAngleX ?? 0);
  }

  /// El modelo espera el rostro alineado: ojos horizontales y centrado.
  /// Recorta con margen, gira según la línea de los ojos y vuelve a recortar al centro.
  /// Posición estándar de ojos, nariz y comisuras en un rostro de 112x112 (la que usan SFace y ArcFace).
  static const _referencia = [
    [38.2946, 51.6963], // ojo a la izquierda de la imagen
    [73.5318, 51.5014], // ojo a la derecha
    [56.0252, 71.7366], // nariz
    [41.5493, 92.3655], // comisura izquierda
    [70.7299, 92.2041], // comisura derecha
  ];

  /// Rostro alineado de 112x112: lleva ojos, nariz y boca a la posición estándar con una transformación
  /// de semejanza (giro + escala + traslado) por mínimos cuadrados. Es la preparación que espera el modelo;
  /// un recorte simple del recuadro baja mucho la similitud entre fotos de la misma persona.
  img.Image _alinear(img.Image imagen, Face cara) {
    Point<int>? lm(FaceLandmarkType t) => cara.landmarks[t]?.position;
    final ojos = [lm(FaceLandmarkType.leftEye), lm(FaceLandmarkType.rightEye)];
    final boca = [lm(FaceLandmarkType.leftMouth), lm(FaceLandmarkType.rightMouth)];
    final nariz = lm(FaceLandmarkType.noseBase);
    if (ojos.contains(null) || boca.contains(null) || nariz == null) {
      return img.copyResize(_recortar(imagen, cara.boundingBox, 0.1), width: 112, height: 112);
    }
    // Por posición en la imagen (así no importa si el cuadro viene en espejo).
    ojos.sort((p, q) => p!.x.compareTo(q!.x));
    boca.sort((p, q) => p!.x.compareTo(q!.x));
    final origen = [ojos[0]!, ojos[1]!, nariz, boca[0]!, boca[1]!];

    // Semejanza por mínimos cuadrados: destino = [[a, -b], [b, a]] · origen + t.
    double msx = 0, msy = 0, mdx = 0, mdy = 0;
    for (var k = 0; k < 5; k++) {
      msx += origen[k].x; msy += origen[k].y;
      mdx += _referencia[k][0]; mdy += _referencia[k][1];
    }
    msx /= 5; msy /= 5; mdx /= 5; mdy /= 5;
    double num1 = 0, num2 = 0, den = 0;
    for (var k = 0; k < 5; k++) {
      final sx = origen[k].x - msx, sy = origen[k].y - msy;
      final dx = _referencia[k][0] - mdx, dy = _referencia[k][1] - mdy;
      num1 += sx * dx + sy * dy;
      num2 += sx * dy - sy * dx;
      den += sx * sx + sy * sy;
    }
    if (den == 0) return img.copyResize(_recortar(imagen, cara.boundingBox, 0.1), width: 112, height: 112);
    final a = num1 / den, b = num2 / den;
    final tx = mdx - (a * msx - b * msy);
    final ty = mdy - (b * msx + a * msy);

    // Para cada píxel del resultado se busca su punto en la imagen original (transformación inversa).
    final k2 = a * a + b * b;
    final salida = img.Image(width: 112, height: 112);
    for (var y = 0; y < 112; y++) {
      for (var x = 0; x < 112; x++) {
        final u = x - tx, v = y - ty;
        final ox = (a * u + b * v) / k2;
        final oy = (-b * u + a * v) / k2;
        final p = imagen.getPixelInterpolate(ox, oy, interpolation: img.Interpolation.linear);
        salida.setPixelRgb(x, y, p.r, p.g, p.b);
      }
    }
    return salida;
  }

  img.Image _recortar(img.Image imagen, Rect caja, double margen) {
    final mx = caja.width * margen, my = caja.height * margen;
    final x = (caja.left - mx).clamp(0, imagen.width - 1).toInt();
    final y = (caja.top - my).clamp(0, imagen.height - 1).toInt();
    final w = (caja.width + 2 * mx).clamp(1, imagen.width - x).toInt();
    final h = (caja.height + 2 * my).clamp(1, imagen.height - y).toInt();
    return img.copyCrop(imagen, x: x, y: y, width: w, height: h);
  }

  /// Foto que se sube como evidencia, sin franjas negras en las orillas (JPEG 90).
  /// Con [cara]: recorte vertical 3:4 de cabeza y hombros, centrado en la cara y sin reducir, para que la cara
  /// ocupe la foto y no el techo o la pared. Sin cara (gafete): el cuadro completo.
  /// En los dos casos el lado mayor queda en máximo [Config.fotoLado] px.
  Future<File> _evidencia(img.Image cuadro, {Rect? cara}) async {
    var base = cuadro;
    if (cara != null) {
      final w = cuadro.width.toDouble(), h = cuadro.height.toDouble();
      var ancho = math.min(cara.width * 2.4, w);
      var alto = math.min(ancho * 4 / 3, h);
      ancho = math.min(ancho, alto * 3 / 4); // si el alto se topó con la imagen, se angosta para seguir en 3:4
      final x0 = (cara.center.dx - ancho / 2).clamp(0.0, w - ancho);
      final y0 = (cara.center.dy - alto * 0.42).clamp(0.0, h - alto);
      base = img.copyCrop(cuadro, x: x0.round(), y: y0.round(), width: ancho.round(), height: alto.round());
    }
    final imagen = sinBordesNegros(base);
    final lado = Config.fotoLado;
    final mayor = math.max(imagen.width, imagen.height);
    final lista = mayor <= lado
        ? imagen
        : (imagen.width >= imagen.height ? img.copyResize(imagen, width: lado) : img.copyResize(imagen, height: lado));
    final dir = await getTemporaryDirectory();
    final f = File(p.join(dir.path, 'evidencia_${DateTime.now().millisecondsSinceEpoch}.jpg'));
    await f.writeAsBytes(img.encodeJpg(lista, quality: 90));
    return f;
  }
}
