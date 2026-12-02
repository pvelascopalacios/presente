import 'package:flutter/material.dart';

/// Marca de Presente: cuadro verde azulado con la palomita que levanta la mano.
/// Con [conNombre] agrega la palabra "presente" a la derecha.
class MarcaPresente extends StatelessWidget {
  const MarcaPresente({super.key, this.tamano = 32, this.conNombre = false, this.fondo = const Color(0xFF14B8A6)});

  final double tamano;
  final bool conNombre;
  final Color fondo;

  @override
  Widget build(BuildContext context) {
    final icono = Semantics(
      label: 'Presente',
      image: true,
      child: SizedBox(width: tamano, height: tamano, child: CustomPaint(painter: _PintorMarca(fondo))),
    );
    if (!conNombre) {
      return icono;
    }
    return Row(mainAxisSize: MainAxisSize.min, children: [
      icono,
      SizedBox(width: tamano * 0.3),
      Text('presente',
          style: TextStyle(fontSize: tamano * 0.8, fontWeight: FontWeight.w700, letterSpacing: -0.5, color: Colors.white)),
    ]);
  }
}

/// Dibuja el logo en un lienzo de 84×84 escalado al tamaño pedido.
class _PintorMarca extends CustomPainter {
  _PintorMarca(this.fondo);

  final Color fondo;

  @override
  void paint(Canvas canvas, Size size) {
    final k = size.width / 84;
    canvas.scale(k);
    canvas.drawRRect(
      RRect.fromRectAndRadius(const Rect.fromLTWH(0, 0, 84, 84), const Radius.circular(20)),
      Paint()..color = fondo,
    );
    final blanco = Paint()..color = Colors.white;
    canvas.drawCircle(const Offset(58.5, 25.5), 7, blanco);
    final trazo = Paint()
      ..color = Colors.white
      ..style = PaintingStyle.stroke
      ..strokeWidth = 8
      ..strokeCap = StrokeCap.round
      ..strokeJoin = StrokeJoin.round;
    final p = Path()
      ..moveTo(22.5, 47.5)
      ..lineTo(36.5, 61.5)
      ..lineTo(58.5, 37.5);
    canvas.drawPath(p, trazo);
  }

  @override
  bool shouldRepaint(_PintorMarca old) => old.fondo != fondo;
}
