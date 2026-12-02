import 'package:image/image.dart' as img;
import 'package:tflite_flutter/tflite_flutter.dart';

import '../config.dart';

/// Detección pasiva de suplantación (foto impresa o pantalla) con un modelo opcional.
/// Si el modelo no está en assets/models, devuelve null y la checada se registra sin esa revisión.
/// Se espera un clasificador con salida softmax donde [indiceReal] es la clase "rostro real".
class AntiSpoof {
  AntiSpoof._();
  static final AntiSpoof instance = AntiSpoof._();

  static const indiceReal = 1;

  Interpreter? _interpreter;
  bool _intentado = false;
  int _lado = 80;
  int _clases = 3;

  Future<void> cargar() async {
    if (_intentado) return;
    _intentado = true;
    try {
      _interpreter = await Interpreter.fromAsset(Config.antiSpoofAsset);
      _lado = _interpreter!.getInputTensor(0).shape[1];
      _clases = _interpreter!.getOutputTensor(0).shape.last;
    } catch (_) {
      _interpreter = null;
    }
  }

  /// Probabilidad (0 a 1) de que NO sea un rostro real. null si no hay modelo.
  double? probabilidadSuplantacion(img.Image rostroConMargen) {
    if (_interpreter == null) return null;
    final r = img.copyResize(rostroConMargen, width: _lado, height: _lado);
    final entrada = List.generate(
        1, (_) => List.generate(_lado, (y) => List.generate(_lado, (x) {
              final p = r.getPixel(x, y);
              return [p.r / 255.0, p.g / 255.0, p.b / 255.0];
            })));
    final salida = List.generate(1, (_) => List<double>.filled(_clases, 0));
    _interpreter!.run(entrada, salida);
        final real = salida[0][indiceReal.clamp(0, _clases - 1).toInt()];
    return (1 - real).clamp(0.0, 1.0);
  }
}
