import 'package:flutter/material.dart';

import '../../services/estado_kiosco.dart';
import '../tema.dart';

/// "En línea · 0 checadas en cola · v1.0.0"
class BarraEstado extends StatelessWidget {
  const BarraEstado({super.key});

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: EstadoKiosco.instance,
      builder: (context, _) {
        final e = EstadoKiosco.instance;
        return Row(children: [
          Container(
            width: 8,
            height: 8,
            decoration: BoxDecoration(shape: BoxShape.circle, color: e.enLinea ? Tema.acento : Tema.aviso),
          ),
          const SizedBox(width: 8),
          Text(
            '${e.enLinea ? 'En línea' : 'Sin conexión'} · ${e.pendientes} en cola · v${e.versionApp}',
            style: const TextStyle(fontSize: 13, color: Tema.textoTenue),
          ),
        ]);
      },
    );
  }
}
