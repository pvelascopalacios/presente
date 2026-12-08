import 'dart:async';
import 'dart:math';

import 'package:camera/camera.dart';
import 'package:google_mlkit_face_detection/google_mlkit_face_detection.dart';

import '../services/estado_kiosco.dart';
import 'face_analyzer.dart';

/// Gestos que se pueden pedir. Se elige uno al azar en cada checada: un video preparado no sabe cuál toca.
enum Reto {
  parpadeo('PARPADEO', 'Parpadea dos veces'),
  giro('GIRO', 'Voltea la cabeza a un lado y regresa'),
  sonrisa('SONRISA', 'Sonríe');

  const Reto(this.clave, this.indicacion);

  /// Lo que se guarda en la checada (PARPADEO, GIRO, SONRISA).
  final String clave;
  final String indicacion;
}

enum ResultadoReto {
  cumplido,

  /// No hizo el gesto a tiempo.
  sinGesto,

  /// La cara cambió de lugar de golpe a la mitad (alguien quitó una foto y se puso otra persona).
  otraCara,
}

/// Prueba de vida: cuándo pedirla y qué gesto.
class PruebaVida {
  PruebaVida._();

  static final _azar = Random();

  /// Cuánto tiempo tiene la persona para hacer el gesto.
  static const limite = Duration(seconds: 6);

  /// Con "solo si algo se ve raro", también se pide de vez en cuando al azar (1 de cada 10): así nadie
  /// sabe cuándo le va a tocar y una foto no es un plan seguro.
  static const _probabilidadAzar = 0.10;

  /// Margen sobre el umbral de coincidencia: por debajo, el parecido se considera bajo y se pide el gesto.
  static const _margenParecido = 0.06;

  /// Gestos que se sortean. El giro no entra: inclinar una foto impresa o el celular que la muestra
  /// también "voltea" la cara para el detector. Parpadear y sonreír no se pueden fingir con una foto.
  static const _sorteables = [Reto.parpadeo, Reto.sonrisa];

  static Reto alAzar() => _sorteables[_azar.nextInt(_sorteables.length)];

  /// Si hay que pedir el gesto para esta checada (ya reconocida con coincidencia alta).
  /// [suplantacion]: probabilidad de foto o pantalla del modelo pasivo (null si el equipo no lo trae).
  static bool requerida(double similitud, double? suplantacion) {
    final e = EstadoKiosco.instance;
    switch (e.pruebaVida) {
      case 'APAGADA':
        return false;
      case 'SIEMPRE':
        return true;
      default: // SOSPECHA
        // Sin el modelo anti-foto en el equipo no hay forma de sospechar de una foto con buen parecido:
        // entonces se pide siempre. Cuando el modelo está, solo se pide si algo se ve raro.
        if (suplantacion == null) return true;
        if (suplantacion >= e.umbralSuplantacion * 0.6) return true;
        if (similitud < e.umbralCoincidencia + _margenParecido) return true;
        return _azar.nextDouble() < _probabilidadAzar;
    }
  }
}

/// Una prueba en curso: la pantalla le pasa los cuadros del video hasta que se cumple, la cara cambia
/// o se acaba el tiempo. Usa el detector con ojos y sonrisa (más lento que el rápido, pero solo dura segundos).
class SesionPruebaVida {
  SesionPruebaVida(this.reto);

  final Reto reto;
  final _fin = Completer<ResultadoReto>();
  bool _ocupado = false;

  // Seguimiento de la cara: si salta de lugar entre cuadros, es otra.
  double? _centroX;
  double? _centroY;
  double? _ancho;

  // Parpadeo: ojos abiertos → cerrados → abiertos, dos veces.
  bool _ojosCerrados = false;
  bool _vioOjosAbiertos = false;
  int _parpadeos = 0;

  // Giro: ángulo inicial, salida a un lado (más de 22°) y regreso al centro.
  double? _anguloInicial;
  bool _volteo = false;

  // Sonrisa: primero cara seria, luego sonrisa clara.
  bool _vioSeria = false;

  bool get terminada => _fin.isCompleted;

  /// Espera el resultado; si se acaba el tiempo, es "sin gesto".
  Future<ResultadoReto> esperar() async {
    final r = await _fin.future.timeout(PruebaVida.limite, onTimeout: () => ResultadoReto.sinGesto);
    _terminar(r);
    return r;
  }

  void _terminar(ResultadoReto r) {
    if (!_fin.isCompleted) _fin.complete(r);
  }

  /// Se llama con cada cuadro del video. Si aún procesa el anterior, este se salta.
  Future<void> alimentar(CameraImage imagen, CameraController c) async {
    if (_ocupado || terminada) return;
    _ocupado = true;
    try {
      final entrada = FaceAnalyzer.instance.aInputImage(imagen, c);
      if (entrada == null) return;
      final caras = await FaceAnalyzer.instance.detectarGestos(entrada);
      if (caras.length != 1) return; // nadie o varias: se espera al siguiente cuadro
      _evaluar(caras.first);
    } catch (_) {
      // Un cuadro que falla no decide nada; el tiempo límite cuida que no se quede esperando.
    } finally {
      _ocupado = false;
    }
  }

  void _evaluar(Face f) {
    final caja = f.boundingBox;
    final cx = caja.center.dx, cy = caja.center.dy, w = caja.width;
    if (_centroX != null) {
      final salto = sqrt(pow(cx - _centroX!, 2) + pow(cy - _centroY!, 2));
      final cambioTam = (w - _ancho!).abs() / _ancho!;
      // Una cabeza que voltea se mueve poco; un cambio brusco de lugar o tamaño es otra cara u otra foto.
      if (salto > _ancho! * 0.6 || cambioTam > 0.45) {
        _terminar(ResultadoReto.otraCara);
        return;
      }
    }
    _centroX = cx;
    _centroY = cy;
    _ancho = w;

    switch (reto) {
      case Reto.parpadeo:
        final izq = f.leftEyeOpenProbability, der = f.rightEyeOpenProbability;
        if (izq == null || der == null) return;
        final abiertos = izq > 0.7 && der > 0.7;
        final cerrados = izq < 0.3 && der < 0.3;
        if (abiertos) {
          if (_ojosCerrados && _vioOjosAbiertos) {
            _parpadeos++;
            if (_parpadeos >= 2) _terminar(ResultadoReto.cumplido);
          }
          _ojosCerrados = false;
          _vioOjosAbiertos = true;
        } else if (cerrados && _vioOjosAbiertos) {
          _ojosCerrados = true;
        }
        break;
      case Reto.giro:
        final y = f.headEulerAngleY;
        if (y == null) return;
        _anguloInicial ??= y;
        final desvio = (y - _anguloInicial!).abs();
        if (!_volteo && desvio > 22) {
          _volteo = true;
        } else if (_volteo && desvio < 10) {
          _terminar(ResultadoReto.cumplido);
        }
        break;
      case Reto.sonrisa:
        final s = f.smilingProbability;
        if (s == null) return;
        if (s < 0.35) {
          _vioSeria = true;
        } else if (_vioSeria && s > 0.8) {
          _terminar(ResultadoReto.cumplido);
        }
        break;
    }
  }
}
