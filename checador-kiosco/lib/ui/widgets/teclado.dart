import 'package:flutter/material.dart';

import '../tema.dart';

/// Teclado en pantalla. [teclas] define qué se puede teclear (números o el alfabeto del código).
class Teclado extends StatelessWidget {
  final List<String> teclas;
  final int columnas;
  final ValueChanged<String> alTeclear;
  final VoidCallback alBorrar;
  final VoidCallback? alConfirmar;
  final String textoConfirmar;

  const Teclado({
    super.key,
    required this.teclas,
    required this.alTeclear,
    required this.alBorrar,
    this.alConfirmar,
    this.columnas = 3,
    this.textoConfirmar = 'Aceptar',
  });

  static const numeros = ['1', '2', '3', '4', '5', '6', '7', '8', '9'];

  @override
  Widget build(BuildContext context) {
    final botones = <Widget>[
      for (final t in teclas) _tecla(t, () => alTeclear(t)),
    ];
    return Column(
      mainAxisSize: MainAxisSize.min,
      children: [
        GridView.count(
          shrinkWrap: true,
          physics: const NeverScrollableScrollPhysics(),
          crossAxisCount: columnas,
          mainAxisSpacing: 10,
          crossAxisSpacing: 10,
          childAspectRatio: columnas >= 6 ? 1.1 : 1.8,
          children: botones,
        ),
        const SizedBox(height: 10),
        Row(children: [
          Expanded(child: _accion('Borrar', alBorrar, false)),
          if (teclas == numeros) ...[const SizedBox(width: 10), Expanded(child: _tecla('0', () => alTeclear('0')))],
          const SizedBox(width: 10),
          Expanded(child: _accion(textoConfirmar, alConfirmar, true)),
        ]),
      ],
    );
  }

  Widget _tecla(String t, VoidCallback onTap) => Material(
        color: Tema.superficie,
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14), side: const BorderSide(color: Tema.borde)),
        child: InkWell(
          borderRadius: BorderRadius.circular(14),
          onTap: onTap,
          child: Center(child: Text(t, style: const TextStyle(fontSize: 26, fontWeight: FontWeight.w700, color: Tema.texto))),
        ),
      );

  /// [onTap] null = deshabilitado (se ve atenuado, no desaparece).
  Widget _accion(String t, VoidCallback? onTap, bool principal) => SizedBox(
        height: 64,
        child: Material(
          color: principal ? (onTap == null ? Tema.borde : Tema.acento) : Colors.transparent,
          shape: RoundedRectangleBorder(
              borderRadius: BorderRadius.circular(14),
              side: BorderSide(color: principal ? (onTap == null ? Tema.borde : Tema.acento) : Tema.bordeFuerte)),
          child: InkWell(
            borderRadius: BorderRadius.circular(14),
            onTap: onTap,
            child: Center(
                child: Text(t,
                    style: TextStyle(
                        fontSize: 18,
                        fontWeight: FontWeight.w700,
                        color: principal ? (onTap == null ? Tema.textoTenue : Tema.fondo) : Tema.texto))),
          ),
        ),
      );
}
