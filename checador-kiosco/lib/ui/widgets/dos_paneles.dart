import 'package:flutter/material.dart';

/// Acomoda dos paneles según el espacio disponible:
/// - Horizontal: [principal] a la izquierda (ocupa lo que sobra) y [lateral] a la derecha con [anchoLateral].
/// - Vertical: [principal] arriba y [lateral] abajo, repartidos con [flexPrincipal] : [flexLateral];
///   el lateral se centra con un ancho máximo para que teclados y tarjetas no se estiren de más.
class DosPaneles extends StatelessWidget {
  final Widget principal;
  final Widget lateral;
  final double anchoLateral;
  final double separacion;
  final int flexPrincipal;
  final int flexLateral;
  final double anchoMaxVertical;

  /// Para pantallas de texto y teclado (sin partes que deban llenar el alto): si el contenido no cabe
  /// (p. ej. en un celular), se desliza en lugar de desbordarse. No usar con un [Expanded] dentro de los paneles.
  final bool desplazable;

  const DosPaneles({
    super.key,
    required this.principal,
    required this.lateral,
    required this.anchoLateral,
    this.separacion = 24,
    this.flexPrincipal = 1,
    this.flexLateral = 1,
    this.anchoMaxVertical = 560,
    this.desplazable = false,
  });

  @override
  Widget build(BuildContext context) {
    return LayoutBuilder(builder: (context, restricciones) {
      final horizontal = restricciones.maxWidth >= restricciones.maxHeight;
      if (desplazable) {
        if (horizontal) {
          return Row(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
            Expanded(child: _centradoDesplazable(principal, restricciones.maxHeight)),
            SizedBox(width: separacion),
            SizedBox(width: anchoLateral, child: _centradoDesplazable(lateral, restricciones.maxHeight)),
          ]);
        }
        return SingleChildScrollView(
          child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
            principal,
            SizedBox(height: separacion),
            Center(
              child: ConstrainedBox(constraints: BoxConstraints(maxWidth: anchoMaxVertical), child: lateral),
            ),
          ]),
        );
      }
      if (horizontal) {
        return Row(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
          Expanded(child: principal),
          SizedBox(width: separacion),
          SizedBox(width: anchoLateral, child: lateral),
        ]);
      }
      return Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        Expanded(flex: flexPrincipal, child: principal),
        SizedBox(height: separacion),
        Expanded(
          flex: flexLateral,
          child: Align(
            alignment: Alignment.topCenter,
            child: ConstrainedBox(constraints: BoxConstraints(maxWidth: anchoMaxVertical), child: lateral),
          ),
        ),
      ]);
    });
  }

  /// Centrado verticalmente si cabe; si no, se desliza.
  static Widget _centradoDesplazable(Widget hijo, double alto) => SingleChildScrollView(
        child: ConstrainedBox(
          constraints: BoxConstraints(minHeight: alto),
          child: Align(alignment: Alignment.centerLeft, child: hijo),
        ),
      );
}
