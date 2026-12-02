import 'dart:math' as math;

import 'package:image/image.dart' as img;

/// Quita las franjas negras (o casi negras y parejas) de las orillas de un cuadro de cámara.
///
/// Algunas cámaras, y el emulador de Android, entregan la imagen dentro de un cuadro más grande
/// relleno de negro. Una orilla es "franja" si es oscura y pareja de punta a punta; una zona oscura
/// de la escena (cabello, ropa) no lo es, porque a lo ancho siempre tiene algo más claro o variado.
img.Image sinBordesNegros(img.Image src) {
  final w = src.width;
  final h = src.height;
  if (w < 32 || h < 32) return src;

  // Se revisa una de cada pocas columnas o filas: suficiente para decidir y rápido en la tablet.
  final pasoX = math.max(1, w ~/ 96);
  final pasoY = math.max(1, h ~/ 96);

  bool fila(int y) {
    var suma = 0.0, min = 255.0, max = 0.0, n = 0;
    for (var x = 0; x < w; x += pasoX) {
      final l = _luz(src.getPixel(x, y));
      suma += l;
      if (l < min) min = l;
      if (l > max) max = l;
      n++;
    }
    return _esFranja(suma / n, min, max);
  }

  bool columna(int x, int y0, int y1) {
    var suma = 0.0, min = 255.0, max = 0.0, n = 0;
    for (var y = y0; y < y1; y += pasoY) {
      final l = _luz(src.getPixel(x, y));
      suma += l;
      if (l < min) min = l;
      if (l > max) max = l;
      n++;
    }
    return n == 0 || _esFranja(suma / n, min, max);
  }

  var arriba = 0;
  while (arriba < h ~/ 2 && fila(arriba)) {
    arriba++;
  }
  var abajo = h;
  while (abajo - 1 > arriba && h - abajo < h ~/ 2 && fila(abajo - 1)) {
    abajo--;
  }
  var izquierda = 0;
  while (izquierda < w ~/ 2 && columna(izquierda, arriba, abajo)) {
    izquierda++;
  }
  var derecha = w;
  while (derecha - 1 > izquierda && w - derecha < w ~/ 2 && columna(derecha - 1, arriba, abajo)) {
    derecha--;
  }

  final nuevoAncho = derecha - izquierda;
  final nuevoAlto = abajo - arriba;
  // Nada que quitar, o quedaría casi todo fuera (una foto muy oscura): se deja igual.
  if ((nuevoAncho == w && nuevoAlto == h) || nuevoAncho < w * 0.5 || nuevoAlto < h * 0.5) {
    return src;
  }
  // Las franjas por compresión pueden dejar 1–2 px de transición: se recorta un poco más.
  const extra = 2;
  final x = math.min(izquierda > 0 ? izquierda + extra : 0, w - 1);
  final y = math.min(arriba > 0 ? arriba + extra : 0, h - 1);
  final x2 = math.max(math.min(derecha < w ? derecha - extra : w, w), x + 1);
  final y2 = math.max(math.min(abajo < h ? abajo - extra : h, h), y + 1);
  return img.copyCrop(src, x: x, y: y, width: x2 - x, height: y2 - y);
}

double _luz(img.Pixel p) => 0.299 * p.r + 0.587 * p.g + 0.114 * p.b;

/// Oscura en promedio, sin puntos claros y casi sin variación.
bool _esFranja(double promedio, double min, double max) => promedio < 40 && max < 64 && (max - min) < 28;
