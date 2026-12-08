import 'dart:math' as math;

import 'package:flutter/material.dart';

import '../tema.dart';

/// Óvalo guía de la cámara. Gris si no hay nadie, verde azulado si ve un rostro,
/// y con una línea que lo rodea mientras reconoce ("quédate quieto").
/// Solo dibuja: no interviene en la detección ni en el reconocimiento.
class AroGuia extends StatefulWidget {
  const AroGuia({super.key, required this.ancho, required this.alto, required this.visto, required this.reconociendo,
      this.gesto = false});

  final double ancho;
  final double alto;
  final bool visto;
  final bool reconociendo;

  /// Prueba de vida en curso: el óvalo se pone ámbar mientras la persona hace el gesto.
  final bool gesto;

  @override
  State<AroGuia> createState() => _AroGuiaState();
}

class _AroGuiaState extends State<AroGuia> with SingleTickerProviderStateMixin {
  late final AnimationController _giro = AnimationController(vsync: this, duration: const Duration(milliseconds: 1400));

  @override
  void initState() {
    super.initState();
    if (widget.reconociendo) _giro.repeat();
  }

  @override
  void didUpdateWidget(AroGuia anterior) {
    super.didUpdateWidget(anterior);
    if (widget.reconociendo && !_giro.isAnimating) {
      _giro.repeat();
    } else if (!widget.reconociendo && _giro.isAnimating) {
      _giro.stop();
    }
  }

  @override
  void dispose() {
    _giro.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final color = widget.gesto ? Tema.aviso : widget.visto ? Tema.acento : Tema.bordeFuerte;
    return SizedBox(
      width: widget.ancho + 24,
      height: widget.alto + 24,
      child: Stack(alignment: Alignment.center, children: [
        AnimatedContainer(
          duration: const Duration(milliseconds: 250),
          width: widget.ancho,
          height: widget.alto,
          decoration: BoxDecoration(
            borderRadius: BorderRadius.all(Radius.elliptical(widget.ancho / 2, widget.alto / 2)),
            border: Border.all(color: color, width: 4),
            boxShadow: widget.gesto
                ? const [BoxShadow(color: Color(0x40F59E0B), blurRadius: 0, spreadRadius: 6)]
                : widget.visto
                    ? const [BoxShadow(color: Color(0x4014B8A6), blurRadius: 0, spreadRadius: 6)]
                    : const [],
          ),
        ),
        if (widget.reconociendo)
          AnimatedBuilder(
            animation: _giro,
            builder: (context, _) => CustomPaint(
              size: Size(widget.ancho + 20, widget.alto + 20),
              painter: _Arco(_giro.value),
            ),
          ),
      ]),
    );
  }
}

class _Arco extends CustomPainter {
  _Arco(this.avance);
  final double avance;

  @override
  void paint(Canvas canvas, Size size) {
    final pincel = Paint()
      ..color = Tema.acentoTexto
      ..style = PaintingStyle.stroke
      ..strokeWidth = 4
      ..strokeCap = StrokeCap.round;
    canvas.drawArc(Offset.zero & size, -math.pi / 2 + avance * 2 * math.pi, math.pi * 0.9, false, pincel);
  }

  @override
  bool shouldRepaint(_Arco anterior) => anterior.avance != avance;
}
