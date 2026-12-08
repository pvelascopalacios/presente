import 'dart:math' as math;
import 'dart:ui' show Rect;

import 'package:image/image.dart' as img;
import 'package:tflite_flutter/tflite_flutter.dart';

import '../config.dart';

/// Un modelo de MiniFASNet y el recorte que espera alrededor del rostro.
class _Red {
  final Interpreter interprete;
  final double escala;
  final int lado;
  _Red(this.interprete, this.escala, this.lado);
}

/// Detección pasiva de suplantación (foto impresa o pantalla) con MiniFASNet (Silent-Face-Anti-Spoofing de
/// Minivision, Apache-2.0): dos modelos chicos con recortes distintos alrededor de la cara (2.7 y 4 veces el
/// recuadro) y se promedia, igual que el proyecto original. Verificados contra el original en PyTorch.
///
/// Entrada de cada modelo: [1, 80, 80, 3] float32, **BGR de 0 a 255 sin normalizar** (con RGB, las fotos
/// salen como reales). Salida: [1, 3] logits; la clase 1 es "rostro real".
/// Si los modelos no están en assets/models, regresa null y la checada se registra sin esta revisión.
class AntiSpoof {
  AntiSpoof._();
  static final AntiSpoof instance = AntiSpoof._();

  static const indiceReal = 1;

  final List<_Red> _redes = [];
  bool _intentado = false;

  bool get disponible => _redes.isNotEmpty;

  Future<void> cargar() async {
    if (_intentado) return;
    _intentado = true;
    for (final (ruta, escala) in Config.antiSpoofModelos) {
      try {
        final i = await Interpreter.fromAsset(ruta);
        _redes.add(_Red(i, escala, i.getInputTensor(0).shape[1]));
      } catch (_) {
        // Sin ese modelo: se usa el otro, o ninguno.
      }
    }
  }

  /// Probabilidad (0 a 1) de que NO sea un rostro real. null si no hay modelos.
  /// [imagen]: el cuadro completo, derecho; [caja]: el recuadro del rostro que dio el detector.
  double? probabilidadSuplantacion(img.Image imagen, Rect caja) {
    if (_redes.isEmpty || caja.width < 2 || caja.height < 2) return null;
    var real = 0.0;
    for (final r in _redes) {
      final recorte = img.copyResize(_recorte(imagen, caja, r.escala), width: r.lado, height: r.lado,
          interpolation: img.Interpolation.linear);
      final entrada = List.generate(
          1, (_) => List.generate(r.lado, (y) => List.generate(r.lado, (x) {
                final p = recorte.getPixel(x, y);
                return [p.b.toDouble(), p.g.toDouble(), p.r.toDouble()]; // BGR, 0-255
              })));
      final salida = List.generate(1, (_) => List<double>.filled(3, 0));
      r.interprete.run(entrada, salida);
      real += _softmax(salida[0])[indiceReal];
    }
    return (1 - real / _redes.length).clamp(0.0, 1.0);
  }

  static List<double> _softmax(List<double> z) {
    final m = z.reduce(math.max);
    final e = z.map((v) => math.exp(v - m)).toList();
    final s = e.reduce((a, b) => a + b);
    return e.map((v) => v / s).toList();
  }

  /// El mismo recorte que el proyecto original (CropImage._get_new_box): un cuadro de [escala] veces el
  /// recuadro, centrado en la cara, recorriéndolo para que no se salga de la imagen.
  static img.Image _recorte(img.Image imagen, Rect caja, double escala) {
    final srcW = imagen.width, srcH = imagen.height;
    final s = math.min((srcH - 1) / caja.height, math.min((srcW - 1) / caja.width, escala));
    final w = caja.width * s, h = caja.height * s;
    final cx = caja.left + caja.width / 2, cy = caja.top + caja.height / 2;
    var x1 = cx - w / 2, y1 = cy - h / 2, x2 = cx + w / 2, y2 = cy + h / 2;
    if (x1 < 0) {
      x2 -= x1;
      x1 = 0;
    }
    if (y1 < 0) {
      y2 -= y1;
      y1 = 0;
    }
    if (x2 > srcW - 1) {
      x1 -= x2 - srcW + 1;
      x2 = srcW - 1.0;
    }
    if (y2 > srcH - 1) {
      y1 -= y2 - srcH + 1;
      y2 = srcH - 1.0;
    }
    final l = x1.toInt().clamp(0, srcW - 1), t = y1.toInt().clamp(0, srcH - 1);
    final ancho = (x2.toInt() - l + 1).clamp(1, srcW - l), alto = (y2.toInt() - t + 1).clamp(1, srcH - t);
    return img.copyCrop(imagen, x: l, y: t, width: ancho, height: alto);
  }
}
