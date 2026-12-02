import 'package:flutter/material.dart';

import '../data/api_client.dart';
import 'widgets/dos_paneles.dart';
import 'tema.dart';
import 'widgets/campo_numerico.dart';

/// Lectura y firma del acuerdo de registro electrónico (prueba plena, art. 132 fr. XXXIV LFT).
class AcuerdoScreen extends StatefulWidget {
  const AcuerdoScreen({super.key});

  @override
  State<AcuerdoScreen> createState() => _AcuerdoScreenState();
}

class _AcuerdoScreenState extends State<AcuerdoScreen> {
  Map<String, dynamic>? _acuerdo;
  String? _error;
  String _metodo = 'FACIAL';
  bool _consentimiento = false;
  bool _acepta = false;
  String _numero = '';
  String _pin = '';
  bool _enviando = false;

  @override
  void initState() {
    super.initState();
    _cargar();
  }

  Future<void> _cargar() async {
    if (_error != null) setState(() => _error = null);
    try {
      final r = await ApiClient.instance.get('/api/kiosco/acuerdo');
      if (r is! Map) {
        throw StateError('Respuesta inesperada del servidor: ${r.runtimeType}');
      }
      if (!mounted) return;
      setState(() => _acuerdo = Map<String, dynamic>.from(r));
    } on ApiError catch (e) {
      if (mounted) setState(() => _error = e.mensaje);
    } catch (e) {
      // Cualquier otro error también se muestra: nunca debe quedarse en "Cargando…".
      debugPrint('Acuerdo: $e');
      if (mounted) setState(() => _error = 'No se pudo cargar el acuerdo ($e)');
    }
  }

  bool get _listo =>
      _acepta && _numero.isNotEmpty && _pin.length >= 4 && (_metodo == 'PIN' || _consentimiento) && !_enviando;

  Future<void> _firmar() async {
    if (!_listo) return;
    setState(() {
      _enviando = true;
      _error = null;
    });
    try {
      await ApiClient.instance.post('/api/kiosco/acuerdo/firmar', {
        'numeroEmpleado': _numero,
        'pin': _pin,
        'acuerdoVersionId': _acuerdo!['acuerdoVersionId'],
        'metodoElegido': _metodo,
        'consentimientoBiometrico': _metodo == 'FACIAL' && _consentimiento,
        'aceptaAcuerdo': _acepta,
      });
      if (!mounted) return;
      await showDialog<void>(
        context: context,
        builder: (_) => AlertDialog(
          backgroundColor: Tema.superficie,
          title: const Text('Acuerdo firmado'),
          content: Text(_metodo == 'FACIAL'
              ? 'Ahora pide a RH tu código para registrar tu rostro.'
              : 'Checarás con tu número y PIN.'),
          actions: [TextButton(onPressed: () => Navigator.of(context).pop(), child: const Text('Listo'))],
        ),
      );
      if (mounted) Navigator.of(context).pop();
    } on ApiError catch (e) {
      setState(() {
        _error = e.mensaje;
        _pin = '';
      });
    } finally {
      if (mounted) setState(() => _enviando = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final a = _acuerdo;
    return Scaffold(
      body: Padding(
        padding: const EdgeInsets.all(24),
        child: DosPaneles(
          anchoLateral: 440,
          separacion: 24,
          flexPrincipal: 4,
          flexLateral: 6,
          anchoMaxVertical: 560,
          principal: Container(
              padding: const EdgeInsets.all(24),
              decoration: Tema.tarjeta(radio: 24),
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Row(children: [
                  IconButton(onPressed: () => Navigator.of(context).pop(), icon: const Icon(Icons.close)),
                  const SizedBox(width: 8),
                  Expanded(
                      child: Text(a?['titulo'] as String? ?? 'Acuerdo de registro',
                          style: const TextStyle(fontSize: 24, fontWeight: FontWeight.w700))),
                ]),
                if (a != null)
                  Text('Versión ${a['version']} · Art. 132 fr. XXXIV, Ley Federal del Trabajo',
                      style: const TextStyle(fontSize: 13, color: Tema.textoTenue)),
                const SizedBox(height: 16),
                Expanded(
                  child: a == null
                      ? Center(
                          child: Column(mainAxisSize: MainAxisSize.min, children: [
                            Text(_error ?? 'Cargando…',
                                textAlign: TextAlign.center, style: const TextStyle(color: Tema.textoSuave)),
                            if (_error != null) ...[
                              const SizedBox(height: 16),
                              OutlinedButton(onPressed: _cargar, child: const Text('Reintentar')),
                            ],
                          ]),
                        )
                      : SingleChildScrollView(
                          child: Text(a['texto'] as String,
                              style: const TextStyle(fontSize: 17, height: 1.5, color: Tema.textoSuave))),
                ),
              ]),
            ),
          lateral: SingleChildScrollView(
              child: Column(crossAxisAlignment: CrossAxisAlignment.stretch, children: [
                const Text('Elige cómo checar', style: TextStyle(fontSize: 16, fontWeight: FontWeight.w700)),
                RadioListTile<String>(
                  value: 'FACIAL',
                  groupValue: _metodo,
                  onChanged: (v) => setState(() => _metodo = v!),
                  title: const Text('Reconocimiento facial'),
                  subtitle: const Text('Doy consentimiento expreso para el uso de mi rostro (dato biométrico).'),
                ),
                RadioListTile<String>(
                  value: 'PIN',
                  groupValue: _metodo,
                  onChanged: (v) => setState(() => _metodo = v!),
                  title: const Text('Sin biometría: PIN'),
                  subtitle: const Text('Mismo registro legal, sin guardar mi rostro.'),
                ),
                if (_metodo == 'FACIAL')
                  CheckboxListTile(
                    value: _consentimiento,
                    onChanged: (v) => setState(() => _consentimiento = v ?? false),
                    title: const Text('Otorgo mi consentimiento biométrico'),
                  ),
                CheckboxListTile(
                  value: _acepta,
                  onChanged: (v) => setState(() => _acepta = v ?? false),
                  title: const Text('Leí y acepto el acuerdo y el aviso de privacidad'),
                ),
                const SizedBox(height: 8),
                Container(
                  padding: const EdgeInsets.all(16),
                  decoration: Tema.tarjeta(radio: 16),
                  child: Row(crossAxisAlignment: CrossAxisAlignment.start, children: [
                    Expanded(
                      child: CampoNumerico(
                        etiqueta: 'Número',
                        valor: _numero,
                        maximo: 8,
                        autofocus: false,
                        alCambiar: (v) => setState(() => _numero = v),
                      ),
                    ),
                    const SizedBox(width: 12),
                    Expanded(
                      child: CampoNumerico(
                        etiqueta: 'PIN',
                        valor: _pin,
                        maximo: 6,
                        oculto: true,
                        autofocus: false,
                        alCambiar: (v) => setState(() => _pin = v),
                        alEnviar: () {
                          if (_listo) _firmar();
                        },
                      ),
                    ),
                  ]),
                ),
                const SizedBox(height: 12),
                BotonPrincipal(texto: _enviando ? 'Firmando…' : 'Firmar acuerdo', alTocar: _listo ? _firmar : null),
                if (_error != null && a != null) ...[
                  const SizedBox(height: 10),
                  Text(_error!, style: const TextStyle(color: Tema.error)),
                ],
              ]),
            ),
        ),
      ),
    );
  }
}
