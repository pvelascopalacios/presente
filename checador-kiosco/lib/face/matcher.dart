import 'dart:typed_data';

import '../data/plantillas_store.dart';

class Coincidencia {
  final PlantillaEmpleado empleado;
  final double similitud;

  Coincidencia(this.empleado, this.similitud);
}

/// Busca al empleado más parecido: para cada uno toma la mejor de sus plantillas (similitud coseno).
/// Con vectores de norma 1, el coseno es el producto punto.
class FaceMatcher {
  static Coincidencia? mejor(Float32List v, List<PlantillaEmpleado> plantillas) {
    Coincidencia? mejor;
    for (final e in plantillas) {
      for (final p in e.vectores) {
        if (p.length != v.length) continue;
        var punto = 0.0;
        for (var i = 0; i < v.length; i++) {
          punto += v[i] * p[i];
        }
        final sim = punto.clamp(0.0, 1.0);
        if (mejor == null || sim > mejor.similitud) {
          mejor = Coincidencia(e, sim);
        }
      }
    }
    return mejor;
  }
}
