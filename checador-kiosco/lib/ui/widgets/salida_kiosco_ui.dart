import 'dart:async';

import 'package:flutter/material.dart';

import '../../services/salida_kiosco.dart';
import '../../services/updater.dart';
import '../tema.dart';

/// Envuelve el logo: mantenerlo presionado 5 segundos abre el PIN de salida (solo si la empresa configuró uno).
/// No se anuncia al empleado; RH lo conoce por el panel.
class GestoSalida extends StatefulWidget {
  const GestoSalida({super.key, required this.child});

  final Widget child;

  @override
  State<GestoSalida> createState() => _GestoSalidaState();
}

class _GestoSalidaState extends State<GestoSalida> {
  // El "mantener presionado" de Flutter se reconoce a los 0.5 s; se esperan 4.5 s más.
  static const _espera = Duration(milliseconds: 4500);
  Timer? _timer;

  void _empezar() {
    if (!SalidaKiosco.instance.disponible) return;
    _timer?.cancel();
    _timer = Timer(_espera, () {
      if (mounted) mostrarPinSalida(context);
    });
  }

  void _soltar() {
    _timer?.cancel();
    _timer = null;
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      behavior: HitTestBehavior.opaque,
      onLongPressStart: (_) => _empezar(),
      onLongPressEnd: (_) => _soltar(),
      onLongPressCancel: _soltar,
      child: widget.child,
    );
  }
}

/// Teclado del PIN de salida. Si es correcto, la app deja de estar fija por unos minutos.
Future<void> mostrarPinSalida(BuildContext context) async {
  final ok = await showDialog<bool>(
    context: context,
    barrierDismissible: true,
    builder: (_) => const _DialogoPin(),
  );
  if (ok == true) {
    await SalidaKiosco.instance.pausar();
  }
}

class _DialogoPin extends StatefulWidget {
  const _DialogoPin();

  @override
  State<_DialogoPin> createState() => _DialogoPinState();
}

class _DialogoPinState extends State<_DialogoPin> {
  String _pin = '';
  String? _error;
  bool _revisando = false;

  @override
  void initState() {
    super.initState();
    _mensajeBloqueo();
  }

  void _mensajeBloqueo() {
    final b = SalidaKiosco.instance.bloqueadaHasta;
    if (b != null) {
      final min = b.difference(DateTime.now()).inMinutes + 1;
      _error = 'Demasiados intentos. Espera $min ${min == 1 ? 'minuto' : 'minutos'}.';
    }
  }

  Future<void> _tecla(String t) async {
    if (_revisando || SalidaKiosco.instance.bloqueadaHasta != null) return;
    setState(() {
      _error = null;
      if (t == '⌫') {
        if (_pin.isNotEmpty) _pin = _pin.substring(0, _pin.length - 1);
      } else if (_pin.length < 8) {
        _pin += t;
      }
    });
  }

  Future<void> _entrar() async {
    if (_pin.length < 4 || _revisando) return;
    setState(() => _revisando = true);
    final ok = await SalidaKiosco.instance.verificar(_pin);
    if (!mounted) return;
    if (ok) {
      Navigator.of(context).pop(true);
      return;
    }
    setState(() {
      _revisando = false;
      _pin = '';
      _error = 'PIN incorrecto.';
      _mensajeBloqueo();
    });
  }

  Widget _boton(String t) => Padding(
        padding: const EdgeInsets.all(4),
        child: SizedBox(
          height: 56,
          child: FilledButton(
            style: FilledButton.styleFrom(
              backgroundColor: Tema.fondo,
              foregroundColor: Tema.texto,
              shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)),
            ),
            onPressed: () => _tecla(t),
            child: Text(t, style: const TextStyle(fontSize: 22, fontWeight: FontWeight.w600)),
          ),
        ),
      );

  @override
  Widget build(BuildContext context) {
    final teclas = ['1', '2', '3', '4', '5', '6', '7', '8', '9', '', '0', '⌫'];
    return AlertDialog(
      backgroundColor: Tema.superficie,
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(20)),
      icon: const Icon(Icons.lock_open_outlined, size: 34, color: Tema.acento),
      title: const Text('Salir del modo kiosco', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w700)),
      content: SizedBox(
        width: 320,
        child: Column(mainAxisSize: MainAxisSize.min, children: [
          const Text('PIN de administrador', style: TextStyle(fontSize: 15, color: Tema.textoSuave)),
          const SizedBox(height: 12),
          Text(
            _pin.isEmpty ? '—' : '●' * _pin.length,
            style: const TextStyle(fontSize: 28, letterSpacing: 8, color: Tema.texto),
          ),
          SizedBox(
            height: 22,
            child: _error == null
                ? null
                : Text(_error!, style: const TextStyle(fontSize: 14, color: Tema.error)),
          ),
          const SizedBox(height: 6),
          GridView.count(
            crossAxisCount: 3,
            shrinkWrap: true,
            childAspectRatio: 1.6,
            physics: const NeverScrollableScrollPhysics(),
            children: [for (final t in teclas) t.isEmpty ? const SizedBox() : _boton(t)],
          ),
          const SizedBox(height: 8),
          Text(
            'La app se podrá ocultar ${SalidaKiosco.duracionPausa.inMinutes} minutos y luego se vuelve a fijar sola.',
            textAlign: TextAlign.center,
            style: const TextStyle(fontSize: 13, color: Tema.textoTenue),
          ),
        ]),
      ),
      actionsAlignment: MainAxisAlignment.spaceBetween,
      actions: [
        TextButton(
          onPressed: () => Navigator.of(context).pop(false),
          child: const Text('Cancelar', style: TextStyle(color: Tema.textoSuave, fontSize: 16)),
        ),
        FilledButton(
          style: FilledButton.styleFrom(backgroundColor: Tema.acento, foregroundColor: Tema.fondo),
          onPressed: _pin.length >= 4 && !_revisando ? _entrar : null,
          child: Text(_revisando ? 'Revisando…' : 'Entrar',
              style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w600)),
        ),
      ],
    );
  }
}

/// Franja "Kiosco en pausa · 09:42" con el botón para volver a fijar. Invisible si la app está fija.
/// Franja inferior de la tablet:
/// - Kiosco en pausa (PIN de RH): cuenta regresiva, "Fijar ahora" y, si hay versión nueva, "Instalar".
/// - Sin pausa y con versión nueva descargada (sin bloqueo total): aviso para que RH la instale con su PIN.
///   Con bloqueo total no se avisa: se instala sola cuando nadie está checando.
class FranjaPausaKiosco extends StatelessWidget {
  const FranjaPausaKiosco({super.key});

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: Listenable.merge([SalidaKiosco.instance.restante, Updater.lista, Updater.instalando]),
      builder: (_, __) {
        final falta = SalidaKiosco.instance.restante.value;
        final nueva = Updater.lista.value;
        if (falta != null) return _pausa(falta, nueva);
        if (nueva != null && !Updater.propietario) return _avisoVersion(nueva);
        return const SizedBox.shrink();
      },
    );
  }

  Widget _franja(IconData icono, String texto, List<Widget> botones) {
    return Material(
      color: Tema.avisoFondo,
      child: SafeArea(
        top: false,
        child: Padding(
          padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
          child: Row(children: [
            Icon(icono, color: Tema.aviso, size: 22),
            const SizedBox(width: 10),
            Expanded(
              child: Text(texto, style: const TextStyle(fontSize: 15, color: Tema.aviso, fontWeight: FontWeight.w600)),
            ),
            for (final b in botones) ...[const SizedBox(width: 8), b],
          ]),
        ),
      ),
    );
  }

  Widget _pausa(Duration falta, ActualizacionLista? nueva) {
    final m = falta.inMinutes.toString().padLeft(2, '0');
    final s = (falta.inSeconds % 60).toString().padLeft(2, '0');
    final instalando = Updater.instalando.value;
    return _franja(
      Icons.pause_circle_outline,
      'Kiosco en pausa · se vuelve a fijar en $m:$s. Puedes ocultar la app.',
      [
        if (nueva != null)
          TextButton.icon(
            onPressed: instalando ? null : Updater.instalar,
            style: TextButton.styleFrom(backgroundColor: Tema.acento, foregroundColor: Tema.fondo),
            icon: instalando
                ? const SizedBox(width: 16, height: 16, child: CircularProgressIndicator(strokeWidth: 2))
                : const Icon(Icons.system_update_alt, size: 18),
            label: Text(instalando ? 'Preparando…' : 'Instalar versión ${nueva.versionName}',
                style: const TextStyle(fontWeight: FontWeight.w700)),
          ),
        TextButton(
          onPressed: SalidaKiosco.instance.fijarAhora,
          style: TextButton.styleFrom(backgroundColor: Tema.aviso, foregroundColor: Tema.avisoFondo),
          child: const Text('Fijar ahora', style: TextStyle(fontWeight: FontWeight.w700)),
        ),
      ],
    );
  }

  Widget _avisoVersion(ActualizacionLista nueva) {
    final texto = SalidaKiosco.instance.disponible
        ? 'Versión ${nueva.versionName} lista. RH: mantén presionado el logo, escribe tu PIN y toca Instalar.'
        : 'Versión ${nueva.versionName} lista. RH: configura el PIN de salida en el panel (Tablets) para instalarla.';
    return _franja(Icons.system_update_alt, texto, const []);
  }
}
