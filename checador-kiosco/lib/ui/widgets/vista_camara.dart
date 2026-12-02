import 'package:camera/camera.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../../face/face_analyzer.dart';

/// Vista previa de la cámara que llena su espacio sin deformarse.
/// La dibuja el sistema (GPU), así es fluida. Si el equipo reporta mal su cámara (p. ej. el emulador),
/// se gira con [FaceAnalyzer.ajusteVista], que es 0 en un equipo normal.
class VistaCamara extends StatelessWidget {
  final CameraController controller;

  /// Se conserva por compatibilidad: la vista siempre llena su espacio.
  final bool siempreLlenar;

  const VistaCamara({super.key, required this.controller, this.siempreLlenar = false});

  @override
  Widget build(BuildContext context) {
    return ValueListenableBuilder<CameraValue>(
      valueListenable: controller,
      builder: (context, valor, _) {
        if (!valor.isInitialized) return const ColoredBox(color: Color(0xFF0B1626));
        return ValueListenableBuilder<int>(
          valueListenable: FaceAnalyzer.instance.ajusteVista,
          builder: (context, ajuste, _) {
            // CameraPreview toma su proporción de la orientación que reporta la cámara;
            // se le da exactamente ese tamaño para que nunca se estire.
            final tam = valor.previewSize ?? const Size(1280, 720);
            final o = valor.deviceOrientation;
            final horizontal = o == DeviceOrientation.landscapeLeft || o == DeviceOrientation.landscapeRight;
            Widget vista = SizedBox(
              width: horizontal ? tam.longestSide : tam.shortestSide,
              height: horizontal ? tam.shortestSide : tam.longestSide,
              child: CameraPreview(controller),
            );
            final cuartos = (ajuste ~/ 90) % 4;
            if (cuartos != 0) vista = RotatedBox(quarterTurns: cuartos, child: vista);
            return ClipRect(child: FittedBox(fit: BoxFit.cover, child: vista));
          },
        );
      },
    );
  }
}
