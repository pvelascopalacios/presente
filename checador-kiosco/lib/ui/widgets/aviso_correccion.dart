import 'package:flutter/material.dart';

import '../../data/api_client.dart';
import '../tema.dart';

/// Después de checar: muestra al trabajador las correcciones a su hora, una por una, y registra si está
/// de acuerdo. La respuesta no cambia la corrección; un desacuerdo lo revisa Recursos Humanos.
/// Si no responde (o no hay red), se le vuelve a preguntar la próxima vez que cheque.
class AvisoCorreccion extends StatefulWidget {
  final List<Map<String, dynamic>> correcciones;
  final int empleadoId;

  /// Cada vez que responde (para que la pantalla le dé más tiempo) y al terminar.
  final VoidCallback onRespuesta;
  final VoidCallback onTerminado;

  const AvisoCorreccion({
    super.key,
    required this.correcciones,
    required this.empleadoId,
    required this.onRespuesta,
    required this.onTerminado,
  });

  @override
  State<AvisoCorreccion> createState() => _AvisoCorreccionState();
}

class _AvisoCorreccionState extends State<AvisoCorreccion> {
  int _i = 0;
  bool _enviando = false;
  String? _mensaje;

  Future<void> _responder(bool deAcuerdo) async {
    final c = widget.correcciones[_i];
    setState(() => _enviando = true);
    String? mensaje;
    try {
      await ApiClient.instance.post('/api/kiosco/correcciones/${c['correccionId']}/enterado', {
        'empleadoId': widget.empleadoId,
        'deAcuerdo': deAcuerdo,
      });
      mensaje = deAcuerdo ? 'Gracias, quedó registrado.' : 'Registrado. Recursos Humanos lo revisará contigo.';
    } on ApiError catch (e) {
      // Sin red o error: no pasa nada, se le vuelve a preguntar la próxima vez.
      mensaje = e.sinConexion ? 'Sin conexión: te lo preguntaremos la próxima vez.' : e.mensaje;
    }
    if (!mounted) return;
    widget.onRespuesta();
    setState(() {
      _enviando = false;
      _i++;
      _mensaje = mensaje;
    });
    if (_i >= widget.correcciones.length) widget.onTerminado();
  }

  @override
  Widget build(BuildContext context) {
    final chico = MediaQuery.sizeOf(context).shortestSide < 600;
    if (_i >= widget.correcciones.length) {
      return Container(
        width: double.infinity,
        padding: const EdgeInsets.all(16),
        decoration: Tema.tarjeta(radio: 16),
        child: Text(_mensaje ?? 'Gracias.', style: const TextStyle(fontSize: 16, color: Tema.acentoTexto)),
      );
    }
    final c = widget.correcciones[_i];
    final antes = c['antes'] as String?;
    final despues = c['despues'] as String?;
    final total = widget.correcciones.length;
    return Container(
      width: double.infinity,
      padding: EdgeInsets.all(chico ? 14 : 18),
      decoration: Tema.tarjeta(radio: 16, bordeColor: Tema.bordeFuerte),
      child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        Row(children: [
          Expanded(
            child: Text(c['titulo'] as String? ?? 'Te corrigieron una checada',
                style: TextStyle(fontSize: chico ? 16 : 18, fontWeight: FontWeight.w700, color: Tema.texto)),
          ),
          if (total > 1) Text('${_i + 1} de $total', style: const TextStyle(fontSize: 13, color: Tema.textoTenue)),
        ]),
        const SizedBox(height: 10),
        Wrap(crossAxisAlignment: WrapCrossAlignment.center, spacing: 10, runSpacing: 4, children: [
          if (antes != null)
            Text(antes,
                style: TextStyle(
                    fontSize: chico ? 17 : 20,
                    color: Tema.textoTenue,
                    decoration: despues != null ? TextDecoration.lineThrough : null)),
          if (antes != null && despues != null) const Icon(Icons.arrow_forward, color: Tema.textoSuave, size: 20),
          if (despues != null)
            Text(despues, style: TextStyle(fontSize: chico ? 20 : 24, fontWeight: FontWeight.w700, color: Tema.acentoTexto)),
          if (despues == null) const Text('Anulada', style: TextStyle(fontSize: 18, color: Tema.aviso)),
        ]),
        const SizedBox(height: 8),
        Text('Motivo: ${c['motivo'] ?? '—'}', style: const TextStyle(fontSize: 14, color: Tema.textoSuave)),
        Text('Corrigió: ${c['corrigio'] ?? '—'}', style: const TextStyle(fontSize: 13, color: Tema.textoTenue)),
        const SizedBox(height: 14),
        Row(children: [
          Expanded(
            child: FilledButton(
              style: FilledButton.styleFrom(backgroundColor: Tema.acento, minimumSize: const Size(0, 56)),
              onPressed: _enviando ? null : () => _responder(true),
              child: const Text('Estoy de acuerdo', style: TextStyle(color: Tema.fondo, fontSize: 16, fontWeight: FontWeight.w600)),
            ),
          ),
          const SizedBox(width: 12),
          Expanded(
            child: OutlinedButton(
              style: OutlinedButton.styleFrom(
                  minimumSize: const Size(0, 56), side: const BorderSide(color: Tema.bordeFuerte)),
              onPressed: _enviando ? null : () => _responder(false),
              child: const Text('No estoy de acuerdo', style: TextStyle(color: Tema.texto, fontSize: 16)),
            ),
          ),
        ]),
        if (_mensaje != null) ...[
          const SizedBox(height: 8),
          Text(_mensaje!, style: const TextStyle(fontSize: 13, color: Tema.textoTenue)),
        ],
        const SizedBox(height: 6),
        const Text('Si no respondes, te lo preguntaremos la próxima vez.',
            style: TextStyle(fontSize: 12, color: Tema.textoTenue)),
      ]),
    );
  }
}
