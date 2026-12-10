import 'dart:async';

import 'package:flutter/material.dart';

import '../config.dart';
import '../services/checada_service.dart';
import 'acuerdo_screen.dart';
import 'widgets/aviso_correccion.dart';
import '../services/hora_sucursal.dart';
import 'tema.dart';

/// "Entrada registrada": saludo, hora, turno y puntualidad. Vuelve sola a la cámara.
class ResultadoScreen extends StatefulWidget {
  final ResultadoChecada resultado;

  const ResultadoScreen({super.key, required this.resultado});

  @override
  State<ResultadoScreen> createState() => _ResultadoScreenState();
}

class _ResultadoScreenState extends State<ResultadoScreen> {
  /// Con correcciones por confirmar, se le da tiempo para leer y responder.
  late final bool _conCorrecciones = widget.resultado.correcciones.isNotEmpty && widget.resultado.empleadoId != null;
  late int _segundos =
      Config.segundosResultado + (widget.resultado.acuerdoPendiente ? 5 : 0) + (_conCorrecciones ? 20 : 0);
  /// Tiempo total de la cuenta regresiva, para la barra (crece si se da más tiempo por las correcciones).
  late int _total = _segundos;
  Timer? _timer;

  void _darTiempo(int segundos) => setState(() {
        _segundos = segundos;
        if (_segundos > _total) _total = _segundos;
      });

  @override
  void initState() {
    super.initState();
    _timer = Timer.periodic(const Duration(seconds: 1), (t) {
      if (_segundos <= 1) {
        t.cancel();
        if (mounted) Navigator.of(context).pop();
      } else {
        setState(() => _segundos--);
      }
    });
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final r = widget.resultado;
    final d = r.data;
    final hora = HoraSucursal.ahora().hour;
    final saludo = hora < 12 ? '¡Buenos días,' : hora < 19 ? '¡Buenas tardes,' : '¡Buenas noches,';
    final primerNombre = r.nombre.split(' ').first;
    final puntualidad = d?['puntualidad'] as String?;
    final esRetardo = puntualidad == 'RETARDO' || puntualidad == 'SALIDA_ANTICIPADA' || puntualidad == 'COMIDA_TARDE'
        || puntualidad == 'SALIDA_SIN_ENTRADA' || puntualidad == 'SALIDA_REPETIDA';
    final minutos = (d?['minutos'] as num?)?.toInt();
    final estadoTexto = switch (puntualidad) {
      'A_TIEMPO' => 'A tiempo',
      'RETARDO' => 'Retardo',
      'SALIDA_ANTICIPADA' => 'Salida anticipada',
      'DESCANSO' => 'Día de descanso',
      'SIN_TURNO' => 'Sin turno asignado',
      // Comida checada: el servidor reconoce la salida a comer y el regreso.
      'COMIDA_SALIDA' => 'Regresa a las ${_mas(d?['horaLocal'] as String?, minutos ?? 0)}',
      'COMIDA_REGRESO' => 'Comida de',
      'COMIDA_TARDE' => 'Comida, de más:',
      // El servidor la tomó como salida porque ya era su hora de salida; RH la revisa.
      'SALIDA_SIN_ENTRADA' => 'Sin entrada hoy · RH lo revisará',
      'SALIDA_REPETIDA' => 'Ya habías salido · RH lo revisará',
      _ => r.guardadaSinConexion ? 'Por enviar' : 'Registrada',
    };
    final conMinutos = minutos != null && puntualidad != 'COMIDA_SALIDA';
    final chico = MediaQuery.sizeOf(context).shortestSide < 600; // celular
    // Entrada: verde azulado; salida: lila; guardada sin conexión: ámbar.
    final (colorTipo, fondoTipo, iconoTipo) = r.guardadaSinConexion
        ? (Tema.aviso, Tema.avisoFondo, Icons.schedule)
        : switch (r.tipo) {
            'SALIDA' => (Tema.salida, Tema.salidaFondo, Icons.logout),
            _ => (Tema.acento, Tema.acentoFondo, Icons.check),
          };
    final datos = [
      _dato('Hora', d?['horaLocal'] as String? ?? '—', grande: true, chico: chico),
      _dato('Tu turno', d?['turno'] as String? ?? '—', chico: chico),
      _dato('Estado', conMinutos ? '$estadoTexto ${duracion(minutos!)}' : estadoTexto,
          color: esRetardo ? Tema.aviso : Tema.acentoTexto, borde: esRetardo ? Tema.avisoFondo : null, chico: chico),
    ];
    final firmar = r.acuerdoPendiente
        ? FilledButton(
            style: FilledButton.styleFrom(backgroundColor: Tema.acento, minimumSize: const Size(220, 56)),
            onPressed: () {
              _timer?.cancel();
              Navigator.of(context).pushReplacement(MaterialPageRoute(builder: (_) => const AcuerdoScreen()));
            },
            child: const Text('Firmar acuerdo ahora', style: TextStyle(color: Tema.fondo, fontSize: 16)),
          )
        : null;
    // Barra que se va llenando hasta volver a la cámara.
    final regreso = Column(crossAxisAlignment: CrossAxisAlignment.start, mainAxisSize: MainAxisSize.min, children: [
      SizedBox(
        width: chico ? double.infinity : 320,
        child: ClipRRect(
          borderRadius: BorderRadius.circular(3),
          child: TweenAnimationBuilder<double>(
            tween: Tween(end: 1 - (_segundos - 1) / _total),
            duration: const Duration(seconds: 1),
            builder: (context, v, _) => LinearProgressIndicator(
                value: v.clamp(0.0, 1.0), minHeight: 5, backgroundColor: Tema.borde, color: colorTipo),
          ),
        ),
      ),
      const SizedBox(height: 6),
      Text('Volviendo a la cámara en $_segundos s', style: const TextStyle(fontSize: 15, color: Tema.textoTenue)),
    ]);
    return Scaffold(
      body: Stack(fit: StackFit.expand, children: [
        // Círculo decorativo del color de la checada.
        Positioned(
          right: -90,
          top: -90,
          child: Container(
            width: chico ? 220 : 340,
            height: chico ? 220 : 340,
            decoration: BoxDecoration(shape: BoxShape.circle, color: colorTipo.withAlpha(28)),
          ),
        ),
        SafeArea(
        child: LayoutBuilder(
          // Se desliza si no cabe (celular en horizontal); si cabe, el pie queda abajo como siempre.
          builder: (context, r0) => SingleChildScrollView(
            child: ConstrainedBox(
              constraints: BoxConstraints(minHeight: r0.maxHeight),
              child: IntrinsicHeight(
                child: Padding(
                  padding: EdgeInsets.all(chico ? 20 : 40),
                  child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Row(children: [
                      // Palomita (o reloj si quedó por enviar) que aparece con un pequeño rebote.
                      TweenAnimationBuilder<double>(
                        tween: Tween(begin: 0.4, end: 1),
                        duration: const Duration(milliseconds: 450),
                        curve: Curves.easeOutBack,
                        builder: (context, v, child) => Transform.scale(scale: v, child: child),
                        child: Container(
                          width: chico ? 52 : 68,
                          height: chico ? 52 : 68,
                          decoration: BoxDecoration(color: colorTipo, shape: BoxShape.circle),
                          child: Icon(iconoTipo, size: chico ? 30 : 40, color: Tema.fondo),
                        ),
                      ),
                      const SizedBox(width: 14),
                      Flexible(
                        child: Container(
                          padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
                          decoration: BoxDecoration(color: fondoTipo, borderRadius: BorderRadius.circular(999)),
                          child: Text(r.mensaje,
                              style: TextStyle(
                                  fontSize: 15,
                                  fontWeight: FontWeight.w600,
                                  color: r.guardadaSinConexion ? Tema.aviso : (r.tipo == 'SALIDA' ? Tema.salida : Tema.acentoTexto))),
                        ),
                      ),
                    ]),
                    SizedBox(height: chico ? 16 : 24),
                    Text(saludo, style: TextStyle(fontSize: chico ? 20 : 24, color: Tema.textoSuave)),
                    Text('$primerNombre!',
                        style: TextStyle(fontSize: chico ? 40 : 60, fontWeight: FontWeight.w700, height: 1.05)),
                    SizedBox(height: chico ? 18 : 28),
                    if (chico)
                      Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                        for (final w in datos) Padding(padding: const EdgeInsets.only(bottom: 10), child: w),
                      ])
                    else
                      Row(children: [
                        Expanded(child: datos[0]),
                        const SizedBox(width: 16),
                        Expanded(child: datos[1]),
                        const SizedBox(width: 16),
                        Expanded(child: datos[2]),
                      ]),
                    const SizedBox(height: 16),
                    if (d?['folio'] != null)
                      Text('Folio ${d!['folio']}', style: const TextStyle(fontSize: 13, color: Tema.textoTenue)),
                    if (_conCorrecciones) ...[
                      const SizedBox(height: 16),
                      AvisoCorreccion(
                        correcciones: r.correcciones,
                        empleadoId: r.empleadoId!,
                        // Cada respuesta le da tiempo para la siguiente; al terminar, vuelve pronto a la cámara.
                        onRespuesta: () => _darTiempo(_segundos < 15 ? 15 : _segundos),
                        onTerminado: () => _darTiempo(4),
                      ),
                    ],
                    const Spacer(),
                    const SizedBox(height: 16),
                    if (chico) ...[
                      if (firmar != null) ...[SizedBox(width: double.infinity, child: firmar), const SizedBox(height: 12)],
                      regreso,
                    ] else
                      Row(children: [regreso, const Spacer(), if (firmar != null) firmar]),
                  ]),
                ),
              ),
            ),
          ),
        ),
        ),
      ]),
    );
  }

  Widget _dato(String etiqueta, String valor, {bool grande = false, Color? color, Color? borde, bool chico = false}) => Container(
          padding: EdgeInsets.all(chico ? 14 : 18),
          decoration: Tema.tarjeta(radio: 16, bordeColor: borde),
          child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
            Text(etiqueta, style: const TextStyle(fontSize: 13, color: Tema.textoTenue)),
            const SizedBox(height: 6),
            Text(valor,
                style: TextStyle(fontSize: grande ? (chico ? 32 : 40) : (chico ? 20 : 26), fontWeight: FontWeight.w700, color: color ?? Tema.texto)),
          ]),
      );

  /// "14:02" + 60 min → "15:02". Si no se entiende la hora, regresa "—".
  static String _mas(String? hhmm, int minutos) {
    final p = hhmm?.split(':');
    if (p == null || p.length < 2) return '—';
    final h = int.tryParse(p[0]);
    final m = int.tryParse(p[1]);
    if (h == null || m == null) return '—';
    final total = (h * 60 + m + minutos) % (24 * 60);
    return '${total ~/ 60}:${(total % 60).toString().padLeft(2, '0')}';
  }
}
