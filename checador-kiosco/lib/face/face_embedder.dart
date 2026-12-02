import 'dart:math' as math;
import 'dart:typed_data';

import 'package:flutter/services.dart';
import 'package:image/image.dart' as img;
import 'package:tflite_flutter/tflite_flutter.dart';

import '../config.dart';

/// SFace (TFLite): rostro alineado de 112x112 → vector de 128 normalizado.
/// El modelo no viene en el repositorio; ver assets/models/README.md.
class FaceEmbedder {
  FaceEmbedder._();
  static final FaceEmbedder instance = FaceEmbedder._();

  Interpreter? _interpreter;
  int _lado = 112;
  int _dimension = 128;

  bool get listo => _interpreter != null;
  int get dimension => _dimension;

  Future<void> cargar() async {
    if (_interpreter != null) return;
    _interpreter = await Interpreter.fromAsset(Config.modeloAsset, options: InterpreterOptions()..threads = 2);
    final entrada = _interpreter!.getInputTensor(0).shape; // [1, 112, 112, 3]
    final salida = _interpreter!.getOutputTensor(0).shape; // [1, 128]
    _lado = entrada[1];
    _dimension = salida.last;
  }

  /// [rostro] ya alineado (112x112, ojos y boca en su lugar). Devuelve el vector con norma 1.
  Float32List calcular(img.Image rostro) {
    final r = rostro.width == _lado && rostro.height == _lado
        ? rostro
        : img.copyResize(rostro, width: _lado, height: _lado, interpolation: img.Interpolation.linear);
    final entrada = Float32List(_lado * _lado * 3);
    var i = 0;
    for (var y = 0; y < _lado; y++) {
      for (var x = 0; x < _lado; x++) {
        final px = r.getPixel(x, y);
        // Igual que OpenCV (FaceRecognizerSF): RGB sin normalizar, 0 a 255.
        entrada[i++] = px.r.toDouble();
        entrada[i++] = px.g.toDouble();
        entrada[i++] = px.b.toDouble();
      }
    }
    final salida = List.generate(1, (_) => List<double>.filled(_dimension, 0));
    _interpreter!.run(entrada.reshape([1, _lado, _lado, 3]), salida);
    return normalizar(salida[0]);
  }

  static Float32List normalizar(List<double> v) {
    var suma = 0.0;
    for (final x in v) {
      suma += x * x;
    }
    final n = math.sqrt(suma);
    final out = Float32List(v.length);
    for (var i = 0; i < v.length; i++) {
      out[i] = n == 0 ? 0 : v[i] / n;
    }
    return out;
  }

  /// Bytes float32 little-endian en Base64, como los espera el backend.
  static Uint8List aBytes(Float32List v) => v.buffer.asUint8List(v.offsetInBytes, v.lengthInBytes);

  static Future<bool> modeloPresente() async {
    try {
      await rootBundle.load(Config.modeloAsset);
      return true;
    } catch (_) {
      return false;
    }
  }
}
