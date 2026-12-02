import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../tema.dart';

/// Campo de números grande que usa el teclado numérico del propio equipo (tablet o celular).
/// Se abre solo al mostrarse; "Listo/Enter" del teclado equivale al botón principal.
class CampoNumerico extends StatefulWidget {
  const CampoNumerico({
    super.key,
    required this.etiqueta,
    required this.valor,
    required this.alCambiar,
    this.maximo = 8,
    this.oculto = false,
    this.pista = '',
    this.autofocus = true,
    this.alEnviar,
  });

  final String etiqueta;

  /// Valor actual (si la pantalla lo cambia, p. ej. lo limpia tras un error, el campo se actualiza).
  final String valor;
  final ValueChanged<String> alCambiar;
  final int maximo;
  final bool oculto;
  final String pista;
  final bool autofocus;
  final VoidCallback? alEnviar;

  @override
  State<CampoNumerico> createState() => _CampoNumericoState();
}

class _CampoNumericoState extends State<CampoNumerico> {
  late final TextEditingController _c = TextEditingController(text: widget.valor);

  @override
  void didUpdateWidget(CampoNumerico anterior) {
    super.didUpdateWidget(anterior);
    if (widget.valor != _c.text) {
      _c.value = TextEditingValue(text: widget.valor, selection: TextSelection.collapsed(offset: widget.valor.length));
    }
  }

  @override
  void dispose() {
    _c.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final chico = MediaQuery.sizeOf(context).shortestSide < 600;
    return Column(crossAxisAlignment: CrossAxisAlignment.stretch, mainAxisSize: MainAxisSize.min, children: [
      Text(widget.etiqueta, style: const TextStyle(fontSize: 14, color: Tema.textoTenue, fontWeight: FontWeight.w600)),
      const SizedBox(height: 8),
      TextField(
        controller: _c,
        autofocus: widget.autofocus,
        obscureText: widget.oculto,
        obscuringCharacter: '●',
        keyboardType: TextInputType.number,
        textInputAction: TextInputAction.done,
        autocorrect: false,
        enableSuggestions: false,
        textAlign: TextAlign.center,
        inputFormatters: [FilteringTextInputFormatter.digitsOnly, LengthLimitingTextInputFormatter(widget.maximo)],
        onChanged: widget.alCambiar,
        onSubmitted: (_) => widget.alEnviar?.call(),
        style: TextStyle(fontSize: chico ? 28 : 34, fontWeight: FontWeight.w700, letterSpacing: 6),
        decoration: InputDecoration(
          hintText: widget.pista,
          hintStyle: const TextStyle(color: Tema.textoTenue, letterSpacing: 6),
          filled: true,
          fillColor: Tema.fondo,
          contentPadding: const EdgeInsets.symmetric(horizontal: 12, vertical: 14),
          enabledBorder: OutlineInputBorder(
              borderRadius: BorderRadius.circular(12), borderSide: const BorderSide(color: Tema.bordeFuerte)),
          focusedBorder: OutlineInputBorder(
              borderRadius: BorderRadius.circular(12), borderSide: const BorderSide(color: Tema.acento, width: 2)),
        ),
      ),
    ]);
  }
}

/// Botón principal grande (deshabilitado se ve atenuado, no desaparece).
class BotonPrincipal extends StatelessWidget {
  const BotonPrincipal({super.key, required this.texto, required this.alTocar});
  final String texto;
  final VoidCallback? alTocar;

  @override
  Widget build(BuildContext context) => SizedBox(
        height: 56,
        child: FilledButton(
          style: FilledButton.styleFrom(
            backgroundColor: Tema.acento,
            foregroundColor: Tema.fondo,
            disabledBackgroundColor: Tema.borde,
            disabledForegroundColor: Tema.textoTenue,
            shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14)),
          ),
          onPressed: alTocar,
          child: Text(texto, style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700)),
        ),
      );
}
