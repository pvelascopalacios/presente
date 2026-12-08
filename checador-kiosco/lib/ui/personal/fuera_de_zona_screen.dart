import 'package:flutter/material.dart';

import '../../services/estado_kiosco.dart';
import '../../services/ubicacion_service.dart';
import '../../services/zona_checado.dart';
import '../tema.dart';

/// El celular está fuera de la zona de checado de su sucursal (modo "No dejar checar").
/// "Volver a intentar" toma la ubicación de nuevo: si ya está dentro, regresa true y se sigue checando.
class FueraDeZonaScreen extends StatefulWidget {
  final double distanciaM;

  const FueraDeZonaScreen({super.key, required this.distanciaM});

  @override
  State<FueraDeZonaScreen> createState() => _FueraDeZonaScreenState();
}

class _FueraDeZonaScreenState extends State<FueraDeZonaScreen> {
  late double _distancia = widget.distanciaM;
  bool _buscando = false;
  String? _nota;

  Future<void> _reintentar() async {
    final z = EstadoKiosco.instance.zona;
    if (z == null) {
      Navigator.of(context).pop(true);
      return;
    }
    setState(() {
      _buscando = true;
      _nota = null;
    });
    final u = await UbicacionService.instance
        .actualizar()
        .timeout(const Duration(seconds: 15), onTimeout: () => UbicacionService.instance.estado.value);
    if (!mounted) return;
    final m = medirZona(z, u);
    if (m.resultado != ResultadoZona.fuera) {
      // Dentro, o el GPS no da para decidir: se deja checar (y RH lo verá si quedó dudoso).
      Navigator.of(context).pop(true);
      return;
    }
    setState(() {
      _buscando = false;
      _distancia = m.distanciaM ?? _distancia;
      _nota = 'Sigues fuera de la zona.';
    });
  }

  @override
  Widget build(BuildContext context) {
    final e = EstadoKiosco.instance;
    final sucursal = e.sucursal.isEmpty ? 'tu sucursal' : e.sucursal;
    return Scaffold(
      body: SafeArea(
        child: Center(
          child: SingleChildScrollView(
            padding: const EdgeInsets.all(24),
            child: ConstrainedBox(
              constraints: const BoxConstraints(maxWidth: 420),
              child: Column(mainAxisSize: MainAxisSize.min, crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                Container(
                  width: 72,
                  height: 72,
                  alignment: Alignment.center,
                  margin: const EdgeInsets.only(bottom: 20),
                  decoration: const BoxDecoration(color: Tema.avisoFondo, shape: BoxShape.circle),
                  child: const Icon(Icons.wrong_location_outlined, size: 38, color: Tema.aviso),
                ),
                const Text('Estás fuera de la sucursal',
                    textAlign: TextAlign.center, style: TextStyle(fontSize: 26, fontWeight: FontWeight.w700, height: 1.15)),
                const SizedBox(height: 10),
                Text('$sucursal está a ${distanciaTexto(_distancia)}. Acércate para checar.',
                    textAlign: TextAlign.center, style: Tema.subtitulo),
                if (_nota != null) ...[
                  const SizedBox(height: 10),
                  Text(_nota!, textAlign: TextAlign.center, style: const TextStyle(fontSize: 14, color: Tema.aviso)),
                ],
                const SizedBox(height: 28),
                SizedBox(
                  height: 56,
                  child: FilledButton.icon(
                    style: FilledButton.styleFrom(
                      backgroundColor: Tema.acento,
                      foregroundColor: Tema.fondo,
                      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14)),
                    ),
                    onPressed: _buscando ? null : _reintentar,
                    icon: _buscando
                        ? const SizedBox(width: 20, height: 20, child: CircularProgressIndicator(strokeWidth: 2.5))
                        : const Icon(Icons.my_location),
                    label: Text(_buscando ? 'Buscando tu ubicación…' : 'Volver a intentar',
                        style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w700)),
                  ),
                ),
                const SizedBox(height: 8),
                TextButton(
                  onPressed: _buscando ? null : () => Navigator.of(context).pop(false),
                  child: const Text('Regresar', style: TextStyle(color: Tema.textoSuave)),
                ),
                const SizedBox(height: 16),
                Text(
                  e.cuadrilla
                      ? '¿Están en otra obra? Avísenle a su jefe para que registre la checada.'
                      : '¿Estás en otra obra o a domicilio? Avísale a tu jefe para que registre tu checada.',
                  textAlign: TextAlign.center,
                  style: const TextStyle(fontSize: 13, color: Tema.textoTenue),
                ),
              ]),
            ),
          ),
        ),
      ),
    );
  }
}
