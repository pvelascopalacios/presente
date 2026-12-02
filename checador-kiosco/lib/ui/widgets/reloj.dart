import 'dart:async';

import 'package:flutter/material.dart';
import 'package:intl/intl.dart';

import '../../services/hora_sucursal.dart';
import '../tema.dart';

class Reloj extends StatefulWidget {
  const Reloj({super.key});

  @override
  State<Reloj> createState() => _RelojState();
}

class _RelojState extends State<Reloj> {
  late Timer _timer;
  DateTime _ahora = HoraSucursal.ahora();

  @override
  void initState() {
    super.initState();
    _timer = Timer.periodic(const Duration(seconds: 1), (_) => setState(() => _ahora = HoraSucursal.ahora()));
  }

  @override
  void dispose() {
    _timer.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final fecha = DateFormat("EEEE, d 'de' MMMM 'de' y", 'es_MX').format(_ahora);
    return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
      RichText(
        text: TextSpan(children: [
          TextSpan(
              text: DateFormat('HH:mm').format(_ahora),
              style: const TextStyle(fontSize: 72, fontWeight: FontWeight.w700, color: Tema.texto, height: 1)),
          TextSpan(
              text: DateFormat(':ss').format(_ahora),
              style: const TextStyle(fontSize: 36, fontWeight: FontWeight.w700, color: Tema.textoTenue)),
        ]),
      ),
      const SizedBox(height: 8),
      Text(fecha[0].toUpperCase() + fecha.substring(1), style: const TextStyle(fontSize: 16, color: Tema.textoTenue)),
    ]);
  }
}
