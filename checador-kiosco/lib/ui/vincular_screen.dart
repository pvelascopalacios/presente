import 'dart:io';

import 'package:device_info_plus/device_info_plus.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../data/api_client.dart';
import '../data/secure_store.dart';
import '../services/estado_kiosco.dart';
import 'tema.dart';
import 'widgets/enlace_privacidad.dart';
import 'widgets/marca_presente.dart';

/// Primer arranque: canjea el código del panel por el token del equipo.
/// El código decide el modo: el de Tablets deja una tablet o un celular de cuadrilla de esa sucursal;
/// el de la ficha de un empleado (checada móvil) deja el celular a nombre de esa persona.
/// Usa el teclado del propio equipo (tablet o celular): es un paso de una sola vez que hace el técnico,
/// y así se adapta a cualquier tamaño de pantalla.
class VincularScreen extends StatefulWidget {
  final VoidCallback alVincular;

  const VincularScreen({super.key, required this.alVincular});

  @override
  State<VincularScreen> createState() => _VincularScreenState();
}

class _VincularScreenState extends State<VincularScreen> {
  final _campo = TextEditingController();
  final _foco = FocusNode();
  String? _error;
  bool _enviando = false;

  String get _codigo => _campo.text.replaceAll('-', '');

  @override
  void initState() {
    super.initState();
    _campo.addListener(() => setState(() {}));
  }

  @override
  void dispose() {
    _campo.dispose();
    _foco.dispose();
    super.dispose();
  }

  Future<void> _vincular() async {
    if (_codigo.length != 8 || _enviando) return;
    FocusScope.of(context).unfocus();
    setState(() {
      _enviando = true;
      _error = null;
    });
    try {
      final r = await ApiClient.instance.post('/api/kiosco/vincular', {
        'codigo': _codigo,
        'versionApp': EstadoKiosco.instance.versionApp,
        'equipo': await _equipo(),
      }) as Map<String, dynamic>;
      await SecureStore.guardarToken(r['token'] as String, {
        'dispositivoId': r['dispositivoId'],
        'codigo': r['codigo'],
        'sucursal': r['sucursal'],
        // Servidores anteriores no mandan el modo: es tablet.
        'modo': r['modo'] ?? 'TABLET',
        'empleadoId': r['empleadoId'],
        'numeroEmpleado': r['numeroEmpleado'],
        'empleado': r['empleado'],
      });
      widget.alVincular();
    } on ApiError catch (e) {
      setState(() => _error = e.mensaje);
    } catch (_) {
      setState(() => _error = 'No se pudo conectar con el servidor. Revisa la red e inténtalo de nuevo.');
    } finally {
      if (mounted) setState(() => _enviando = false);
    }
  }

  /// "Samsung SM-A346M" / "iPhone15,2": se muestra en la ficha del empleado para saber qué celular es.
  Future<String?> _equipo() async {
    try {
      final info = DeviceInfoPlugin();
      String texto;
      if (Platform.isAndroid) {
        final a = await info.androidInfo;
        final marca = a.manufacturer.isEmpty ? '' : a.manufacturer[0].toUpperCase() + a.manufacturer.substring(1);
        texto = '$marca ${a.model}'.trim();
      } else if (Platform.isIOS) {
        final i = await info.iosInfo;
        texto = i.utsname.machine;
      } else {
        return null;
      }
      return texto.length > 60 ? texto.substring(0, 60) : texto;
    } catch (_) {
      return null;
    }
  }

  @override
  Widget build(BuildContext context) {
    final tamano = MediaQuery.sizeOf(context);
    final angosta = tamano.width < 600;
    // Tablet en horizontal: instrucciones a la izquierda y el código a la derecha, para que el botón
    // "Vincular" se vea sin deslizar. En celular o tablet vertical sigue en una sola columna.
    final dosColumnas = tamano.width >= 900 && tamano.width > tamano.height;
    return Scaffold(
      // El contenido sube cuando aparece el teclado del equipo.
      resizeToAvoidBottomInset: true,
      body: SafeArea(
        child: Center(
          child: SingleChildScrollView(
            padding: EdgeInsets.symmetric(horizontal: angosta ? 20 : 48, vertical: angosta ? 20 : (dosColumnas ? 28 : 40)),
            child: dosColumnas
                ? ConstrainedBox(
                    constraints: const BoxConstraints(maxWidth: 1100),
                    child: Row(crossAxisAlignment: CrossAxisAlignment.center, children: [
                      Expanded(
                        child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: _instrucciones(angosta: false)),
                      ),
                      const SizedBox(width: 48),
                      Expanded(child: _tarjetaCodigo(angosta: false)),
                    ]),
                  )
                : ConstrainedBox(
                    constraints: const BoxConstraints(maxWidth: 560),
                    child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                      ..._instrucciones(angosta: angosta),
                      SizedBox(height: angosta ? 8 : 16),
                      _tarjetaCodigo(angosta: angosta),
                    ]),
                  ),
          ),
        ),
      ),
    );
  }

  /// Logo, título, explicación y los dos pasos.
  List<Widget> _instrucciones({required bool angosta}) => [
        Align(alignment: Alignment.centerLeft, child: MarcaPresente(tamano: angosta ? 30 : 36, conNombre: true)),
        SizedBox(height: angosta ? 18 : 28),
        Text(angosta ? 'Vincula este equipo' : 'Vincula esta tablet',
            style: Tema.titulo.copyWith(fontSize: angosta ? 30 : 44)),
        const SizedBox(height: 10),
        Text('Se hace una sola vez. Una tablet o un celular de cuadrilla quedan ligados a su sucursal; un celular personal, a su dueño.',
            style: Tema.subtitulo.copyWith(fontSize: angosta ? 15 : 18)),
        SizedBox(height: angosta ? 20 : 32),
        _paso('1', 'Pide el código a RH',
            'Tablet o celular de cuadrilla: Tablets → Registrar equipo. Celular personal: ficha del empleado → '
            'Checada móvil. Se ve como K7MQ-4TZP.'),
        _paso('2', 'Escríbelo aquí', 'Con el teclado del equipo; el guion se pone solo.'),
      ];

  /// El campo del código, la ayuda, el error y el botón "Vincular".
  Widget _tarjetaCodigo({required bool angosta}) {
    final listo = _codigo.length == 8 && !_enviando;
    return Container(
      padding: EdgeInsets.all(angosta ? 18 : 24),
      decoration: Tema.tarjeta(radio: 20),
      child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
        const Text('Código de vinculación', style: TextStyle(fontSize: 15, fontWeight: FontWeight.w600)),
        const SizedBox(height: 10),
        TextField(
          controller: _campo,
          focusNode: _foco,
          autofocus: true,
          enabled: !_enviando,
          textAlign: TextAlign.center,
          textCapitalization: TextCapitalization.characters,
          // Sin sugerencias ni autocorrección del teclado.
          keyboardType: TextInputType.visiblePassword,
          autocorrect: false,
          enableSuggestions: false,
          textInputAction: TextInputAction.done,
          inputFormatters: [_FormatoCodigo()],
          onSubmitted: (_) => _vincular(),
          style: TextStyle(fontSize: angosta ? 28 : 34, fontWeight: FontWeight.w700, letterSpacing: 4),
          decoration: InputDecoration(
            hintText: 'XXXX-XXXX',
            hintStyle: const TextStyle(color: Tema.textoTenue, letterSpacing: 4),
            filled: true,
            fillColor: Tema.fondo,
            contentPadding: const EdgeInsets.symmetric(horizontal: 12, vertical: 16),
            border: OutlineInputBorder(borderRadius: BorderRadius.circular(12)),
            enabledBorder: OutlineInputBorder(
                borderRadius: BorderRadius.circular(12), borderSide: const BorderSide(color: Tema.bordeFuerte)),
            focusedBorder: OutlineInputBorder(
                borderRadius: BorderRadius.circular(12), borderSide: const BorderSide(color: Tema.acento, width: 2)),
          ),
        ),
        const SizedBox(height: 8),
        Text('${_codigo.length} de 8 · no lleva 0, 1, O, I ni L',
            style: const TextStyle(fontSize: 13, color: Tema.textoTenue)),
        if (_error != null) ...[
          const SizedBox(height: 12),
          Text(_error!, style: const TextStyle(color: Tema.error, fontSize: 15)),
        ],
        const SizedBox(height: 16),
        SizedBox(
          height: 56,
          child: FilledButton(
            style: FilledButton.styleFrom(
              backgroundColor: Tema.acento,
              foregroundColor: Tema.fondo,
              shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14)),
            ),
            onPressed: listo ? _vincular : null,
            child: Text(_enviando ? 'Vinculando…' : 'Vincular',
                style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w600)),
          ),
        ),
        const SizedBox(height: 8),
        const Center(child: EnlacePrivacidad()),
      ]),
    );
  }

  Widget _paso(String n, String t, String d) => Padding(
        padding: const EdgeInsets.only(bottom: 16),
        child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
          Container(
            width: 36,
            height: 36,
            alignment: Alignment.center,
            decoration: BoxDecoration(shape: BoxShape.circle, color: Tema.superficie, border: Border.all(color: Tema.acento, width: 2)),
            child: Text(n, style: const TextStyle(fontSize: 16, fontWeight: FontWeight.w700)),
          ),
          const SizedBox(width: 14),
          Expanded(
            child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
              Text(t, style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w600)),
              const SizedBox(height: 2),
              Text(d, style: const TextStyle(fontSize: 14, color: Tema.textoTenue)),
            ]),
          ),
        ]),
      );
}

/// Deja solo las letras y números válidos del código (en mayúsculas), máximo 8, y pone el guion: "K7MQ-4TZP".
class _FormatoCodigo extends TextInputFormatter {
  static final _validos = RegExp(r'[ABCDEFGHJKMNPQRSTUVWXYZ2-9]');

  @override
  TextEditingValue formatEditUpdate(TextEditingValue anterior, TextEditingValue nuevo) {
    final limpio = nuevo.text.toUpperCase().split('').where(_validos.hasMatch).take(8).join();
    final texto = limpio.length > 4 ? '${limpio.substring(0, 4)}-${limpio.substring(4)}' : limpio;
    return TextEditingValue(text: texto, selection: TextSelection.collapsed(offset: texto.length));
  }
}
