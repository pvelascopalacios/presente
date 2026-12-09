import 'package:flutter/material.dart';

import '../navegacion.dart';
import '../tema.dart';
import 'enlace_privacidad.dart';

Future<bool>? _abierto;

/// Aviso previo al permiso de ubicación (lo exige Google Play: debe ir justo antes de la ventana de
/// Android). Explica para qué se usa y que nunca es en segundo plano. Devuelve true con "Continuar".
/// Si ya está abierto, devuelve el mismo resultado en lugar de abrir otro.
Future<bool> mostrarAvisoUbicacion() => _abierto ??= _mostrar().whenComplete(() => _abierto = null);

Future<bool> _mostrar() async {
  // Puede llamarse mientras se arma la primera pantalla: se espera a que termine.
  await WidgetsBinding.instance.endOfFrame;
  final contexto = navegador.currentContext;
  if (contexto == null || !contexto.mounted) return false;
  final r = await showDialog<bool>(
    context: contexto,
    barrierDismissible: false,
    builder: (_) => const _AvisoUbicacion(),
  );
  return r == true;
}

class _AvisoUbicacion extends StatelessWidget {
  const _AvisoUbicacion();

  @override
  Widget build(BuildContext context) {
    return PopScope(
      // El botón Atrás no cuenta como respuesta (Google no lo permite): hay que elegir.
      canPop: false,
      child: AlertDialog(
        backgroundColor: Tema.superficie,
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(20)),
        icon: const Icon(Icons.location_on_outlined, size: 36, color: Tema.acento),
        title: const Text('Tu ubicación al checar', style: TextStyle(fontSize: 22, fontWeight: FontWeight.w700)),
        content: const Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.start, children: [
          Text(
            'Para registrar dónde checas, Presente toma la ubicación de este celular solo en el momento de checar '
            'y la envía a tu empresa junto con la hora.',
            style: TextStyle(fontSize: 16, color: Tema.textoSuave, height: 1.4),
          ),
          SizedBox(height: 10),
          Text(
            'No te rastrea durante el día ni la toma con la app cerrada.',
            style: TextStyle(fontSize: 16, color: Tema.textoSuave, height: 1.4),
          ),
          SizedBox(height: 10),
          Text(
            'Al continuar, Android te pedirá el permiso. Elige "Mientras se usa la app".',
            style: TextStyle(fontSize: 14, color: Tema.textoTenue, height: 1.4),
          ),
          SizedBox(height: 4),
          EnlacePrivacidad(),
        ]),
        actionsAlignment: MainAxisAlignment.spaceBetween,
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(false),
            child: const Text('Ahora no', style: TextStyle(color: Tema.textoSuave, fontSize: 16)),
          ),
          FilledButton(
            style: FilledButton.styleFrom(backgroundColor: Tema.acento, foregroundColor: Tema.fondo),
            onPressed: () => Navigator.of(context).pop(true),
            child: const Text('Continuar', style: TextStyle(fontSize: 16, fontWeight: FontWeight.w600)),
          ),
        ],
      ),
    );
  }
}
