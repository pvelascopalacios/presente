import 'package:flutter/material.dart';
import 'package:url_launcher/url_launcher.dart';

import '../../config.dart';
import '../tema.dart';

/// Abre la política de privacidad de Presente en el navegador. Google Play y App Store piden que
/// esté también dentro de la app, no solo en la ficha de la tienda.
Future<void> abrirPoliticaPrivacidad() async {
  try {
    await launchUrl(Uri.parse(Config.politicaPrivacidad), mode: LaunchMode.externalApplication);
  } catch (_) {
    // Sin navegador o sin red: no hay nada más que hacer aquí.
  }
}

/// Enlace discreto "Política de privacidad".
class EnlacePrivacidad extends StatelessWidget {
  const EnlacePrivacidad({super.key});

  @override
  Widget build(BuildContext context) {
    return TextButton.icon(
      onPressed: abrirPoliticaPrivacidad,
      icon: const Icon(Icons.privacy_tip_outlined, size: 18, color: Tema.textoTenue),
      label: const Text('Política de privacidad', style: TextStyle(fontSize: 13, color: Tema.textoTenue)),
    );
  }
}
