import 'package:camera/camera.dart';
import 'package:permission_handler/permission_handler.dart';

/// Por qué no se pudo abrir la cámara (la pantalla de inicio muestra qué hacer en cada caso).
enum ProblemaCamara {
  /// Se negó el permiso; se puede volver a pedir.
  permisoNegado,

  /// Se negó con "No volver a preguntar" o lo bloquea una política: solo se activa en Ajustes.
  permisoBloqueado,

  /// La tablet no reporta cámara frontal (ni externa): no sirve como checador.
  sinFrontal,

  /// Otra falla (la usa otra app, error del controlador…).
  otro,
}

class CamaraError implements Exception {
  CamaraError(this.problema, [this.detalle = '']);
  final ProblemaCamara problema;
  final String detalle;

  @override
  String toString() => 'CamaraError($problema) $detalle';
}

/// Una sola cámara frontal para toda la app (inicio, PIN y alta de rostro).
/// Nunca usa la trasera: el empleado se tiene que ver en la pantalla y la foto de evidencia es de su cara.
class Camara {
  Camara._();
  static final Camara instance = Camara._();

  CameraController? controller;

  Future<CameraController> abrir() async {
    if (controller != null && controller!.value.isInitialized) return controller!;

    // 1. Permiso: se pide aquí para poder distinguir "negado" de "bloqueado".
    var estado = await Permission.camera.status;
    if (!estado.isGranted) {
      estado = await Permission.camera.request();
    }
    if (estado.isPermanentlyDenied || estado.isRestricted) {
      throw CamaraError(ProblemaCamara.permisoBloqueado);
    }
    if (!estado.isGranted) {
      throw CamaraError(ProblemaCamara.permisoNegado);
    }

    // 2. Cámara: la frontal (la de selfie). Algunas tablets la reportan como "externa"; la trasera nunca.
    final camaras = await availableCameras();
    CameraDescription? elegida;
    for (final dir in [CameraLensDirection.front, CameraLensDirection.external]) {
      for (final c in camaras) {
        if (c.lensDirection == dir) {
          elegida = c;
          break;
        }
      }
      if (elegida != null) break;
    }
    if (elegida == null) {
      throw CamaraError(ProblemaCamara.sinFrontal, '${camaras.length} cámara(s), ninguna frontal');
    }

    await controller?.dispose();
    controller = CameraController(elegida, ResolutionPreset.high,
        enableAudio: false, imageFormatGroup: ImageFormatGroup.nv21);
    try {
      await controller!.initialize();
    } on CameraException catch (e) {
      await controller?.dispose();
      controller = null;
      final codigo = e.code.toLowerCase();
      if (codigo.contains('denied') || codigo.contains('permission')) {
        throw CamaraError(ProblemaCamara.permisoNegado, e.code);
      }
      throw CamaraError(ProblemaCamara.otro, '${e.code}: ${e.description ?? ''}');
    }
    return controller!;
  }

  Future<void> detenerStream() async {
    final c = controller;
    if (c != null && c.value.isStreamingImages) {
      await c.stopImageStream();
    }
  }

  /// Apaga la cámara. Solo en el celular personal, al salir de checar: no se queda encendida
  /// (la tablet la mantiene abierta todo el día).
  Future<void> cerrar() async {
    final c = controller;
    controller = null;
    if (c == null) return;
    try {
      if (c.value.isStreamingImages) await c.stopImageStream();
    } catch (_) {}
    await c.dispose();
  }

  /// Toma la foto de evidencia (detiene antes el stream si estaba activo).
  Future<XFile> foto() async {
    await detenerStream();
    return controller!.takePicture();
  }
}
