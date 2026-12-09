import 'package:flutter/services.dart' show appFlavor;

/// Configuración de compilación. La URL del backend se pasa al compilar:
///   flutter run --dart-define=API_URL=http://192.168.1.50:8082
/// En el emulador de Android, la máquina anfitriona es 10.0.2.2.
class Config {
  static const apiUrl = String.fromEnvironment('API_URL', defaultValue: 'http://10.0.2.2:8082');

  /// Compilación para Google Play o App Store: la app no se actualiza sola (las tiendas lo prohíben);
  /// las versiones nuevas llegan por la tienda. Se activa con la variante `--flavor tienda`
  /// (o, como antes, con --dart-define=TIENDA=true).
  static const tienda = bool.fromEnvironment('TIENDA') || appFlavor == 'tienda';

  /// Modo personal: una ubicación más vieja que esto se vuelve a pedir al checar.
  static const ubicacionVigente = Duration(minutes: 2);

  /// Política de privacidad pública (la piden Google Play y App Store, también dentro de la app).
  static const politicaPrivacidad = 'https://presentechecador.mx/privacidad';

  /// Modo personal: cada cuánto reporta estado y baja su rostro (cuida batería y datos del celular).
  static const personalHeartbeatSegundos = 900;
  static const personalPlantillasSegundos = 3600;

  /// Modelo de rostro que espera el backend (checador.biometria.modelo).
  /// SFace (OpenCV Zoo, Apache-2.0) convertido a TFLite: rostro alineado 112x112 RGB (0–255) → vector de 128.
  static const modelo = 'sface-128';
  static const modeloAsset = 'assets/models/sface.tflite';
  /// MiniFASNet (anti-foto): modelo y escala del recorte alrededor del recuadro de la cara.
  static const antiSpoofModelos = [
    ('assets/models/antispoof_v2.tflite', 2.7),
    ('assets/models/antispoof_v1se.tflite', 4.0),
  ];

  /// Lado de la foto de evidencia que se sube (px). Mantiene la foto muy por debajo de 2 MB.
  static const fotoLado = 720;

  /// Segundos que se muestra la pantalla de resultado antes de volver a la cámara.
  static const segundosResultado = 5;
}
