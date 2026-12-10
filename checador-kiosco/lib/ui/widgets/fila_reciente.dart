import 'package:flutter/material.dart';

import '../../services/estado_kiosco.dart';
import '../tema.dart';

/// Fila de "Últimas checadas" para el celular: círculo con iniciales (o icono si es personal),
/// tipo y hora, y flecha verde azulada (entrada) o lila (salida).
class FilaReciente extends StatelessWidget {
  const FilaReciente({super.key, required this.checada, this.conNombre = false});

  final ChecadaReciente checada;

  /// Cuadrilla: muestra el nombre de quien checó. Personal: solo tipo y hora.
  final bool conNombre;

  @override
  Widget build(BuildContext context) {
    final r = checada;
    final (fondo, color, icono, tipo) = switch (r.tipo) {
      'ENTRADA' => (Tema.acentoFondo, Tema.acentoTexto, Icons.south_east, 'Entrada'),
      'SALIDA' => (Tema.salidaFondo, Tema.salida, Icons.north_east, 'Salida'),
      _ => (Tema.avisoFondo, Tema.aviso, Icons.schedule, 'Guardada'),
    };
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 6),
      child: Row(children: [
        Container(
          width: 36,
          height: 36,
          alignment: Alignment.center,
          decoration: BoxDecoration(color: fondo, shape: BoxShape.circle),
          child: conNombre
              ? Text(_iniciales(r.nombre), style: TextStyle(fontSize: 13, fontWeight: FontWeight.w700, color: color))
              : Icon(icono, size: 18, color: color),
        ),
        const SizedBox(width: 12),
        Expanded(
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(conNombre ? r.nombre : '$tipo · ${r.hora}',
                maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w600)),
            Text.rich(
              TextSpan(text: conNombre ? '$tipo · ${r.hora} · ' : '', children: [
                TextSpan(text: r.estado,
                    style: r.revisar ? const TextStyle(color: Tema.aviso, fontWeight: FontWeight.w600) : null),
              ]),
              maxLines: 1, overflow: TextOverflow.ellipsis,
              style: const TextStyle(fontSize: 13, color: Tema.textoTenue),
            ),
          ]),
        ),
        if (conNombre) ...[const SizedBox(width: 8), Icon(icono, size: 20, color: color)],
      ]),
    );
  }

  static String _iniciales(String nombre) {
    final partes = nombre.trim().split(RegExp(r'\s+')).where((p) => p.isNotEmpty).toList();
    if (partes.isEmpty) return '?';
    final a = partes.first[0];
    final b = partes.length > 1 ? partes[1][0] : '';
    return (a + b).toUpperCase();
  }
}
