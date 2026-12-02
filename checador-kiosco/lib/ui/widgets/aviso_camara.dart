import 'package:flutter/material.dart';
import 'package:permission_handler/permission_handler.dart';

import '../../services/camara.dart';
import '../tema.dart';

/// Pantalla completa cuando la cámara no se puede usar. Sin cámara no hay checada (ni con PIN,
/// porque lleva foto), así que tapa todo el inicio y explica qué hacer.
class AvisoCamara extends StatelessWidget {
  const AvisoCamara({super.key, required this.problema, required this.reintentar, this.detalle = ''});

  final ProblemaCamara problema;
  final VoidCallback reintentar;
  final String detalle;

  @override
  Widget build(BuildContext context) {
    final (titulo, texto, boton) = switch (problema) {
      ProblemaCamara.permisoNegado => (
          'La app necesita la cámara',
          'El checador reconoce el rostro y toma una foto como evidencia de cada checada. '
              'Toca el botón y elige «Permitir» o «Mientras se usa la app».',
          'Permitir la cámara',
        ),
      ProblemaCamara.permisoBloqueado => (
          'Activa la cámara en Ajustes',
          'El permiso de cámara quedó bloqueado. Abre Ajustes → Permisos → Cámara, elige «Permitir» '
              'y regresa: el checador se reactiva solo.',
          'Abrir Ajustes',
        ),
      ProblemaCamara.sinFrontal => (
          'Esta tablet no tiene cámara frontal',
          'El checador necesita la cámara del lado de la pantalla (la de selfie) para que el empleado se vea '
              'al checar. Usa una tablet con cámara frontal.',
          'Reintentar',
        ),
      ProblemaCamara.otro => (
          'No se pudo abrir la cámara',
          'Puede que otra app la esté usando. Cierra las demás apps y reintenta; si sigue, reinicia la tablet.',
          'Reintentar',
        ),
    };

    return ColoredBox(
      color: Tema.fondo,
      child: Center(
        child: ConstrainedBox(
          constraints: const BoxConstraints(maxWidth: 560),
          child: Padding(
            padding: const EdgeInsets.all(32),
            child: Column(mainAxisSize: MainAxisSize.min, children: [
              Container(
                width: 96,
                height: 96,
                decoration: const BoxDecoration(color: Tema.avisoFondo, shape: BoxShape.circle),
                child: const Icon(Icons.no_photography_outlined, size: 48, color: Tema.aviso),
              ),
              const SizedBox(height: 24),
              Text(titulo, textAlign: TextAlign.center, style: const TextStyle(fontSize: 30, fontWeight: FontWeight.w700)),
              const SizedBox(height: 12),
              Text(texto, textAlign: TextAlign.center, style: Tema.subtitulo),
              const SizedBox(height: 28),
              SizedBox(
                width: double.infinity,
                height: 60,
                child: FilledButton(
                  style: FilledButton.styleFrom(
                    backgroundColor: Tema.acento,
                    foregroundColor: Tema.fondo,
                    shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14)),
                  ),
                  onPressed: problema == ProblemaCamara.permisoBloqueado ? () => openAppSettings() : reintentar,
                  child: Text(boton, style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w600)),
                ),
              ),
              if (problema == ProblemaCamara.permisoBloqueado) ...[
                const SizedBox(height: 8),
                TextButton(
                  onPressed: reintentar,
                  child: const Text('Ya lo activé', style: TextStyle(color: Tema.textoSuave)),
                ),
              ],
              if (detalle.isNotEmpty && problema == ProblemaCamara.otro) ...[
                const SizedBox(height: 12),
                Text(detalle, textAlign: TextAlign.center, style: const TextStyle(fontSize: 12, color: Tema.textoTenue)),
              ],
            ]),
          ),
        ),
      ),
    );
  }
}
