import 'dart:async';

import '../data/api_client.dart';
import '../data/gafetes_store.dart';
import '../face/face_analyzer.dart';
import 'checada_service.dart';
import 'estado_kiosco.dart';
import 'sync_service.dart';

/// Lo que se le dice a la persona cuando su gafete no checó (no es un error de la app).
class AvisoGafete implements Exception {
  final String indicacion;
  final String detalle;
  AvisoGafete(this.indicacion, this.detalle);
}

/// Checar mostrando el gafete a la cámara (tablet y celular de cuadrilla).
/// La pantalla lee el QR en el mismo video del rostro y llama a [checar].
class GafeteChecada {
  GafeteChecada._();
  static final GafeteChecada instance = GafeteChecada._();

  /// QR atendidos hace poco → hasta cuándo no se vuelve a intentar y qué se le dice.
  /// Evita registrar dos veces a quien deja el gafete frente a la cámara, o insistir con uno inválido.
  final Map<String, (DateTime, AvisoGafete)> _recientes = {};

  /// Se busca el QR solo si la empresa usa gafetes (o hay gafetes guardados: sirve aunque arranque sin red).
  bool get disponible {
    final e = EstadoKiosco.instance;
    return !e.personal && (e.gafeteActivo || GafetesStore.instance.hayGafetes);
  }

  Future<ResultadoChecada> checar(String qr) async {
    final ahora = DateTime.now();
    _recientes.removeWhere((_, v) => v.$1.isBefore(ahora));
    final previo = _recientes[qr];
    if (previo != null) throw previo.$2;

    final dueno = GafetesStore.instance.buscar(await GafetesStore.huella(qr));
    if (dueno == null) {
      // Puede ser un gafete recién impreso que este equipo aún no tiene: se bajan de nuevo.
      unawaited(SyncService.instance.refrescarGafetes());
      if (!EstadoKiosco.instance.enLinea) {
        throw _recordar(qr, 8, AvisoGafete('No reconozco este gafete', 'Usa tu rostro o tu PIN'));
      }
    }
    final (foto, similitud) = await FaceAnalyzer.instance.evidenciaGafete(dueno?.empleadoId ?? -1);
    try {
      final r = await ChecadaService.instance.conGafete(qr, dueno?.nombre ?? 'Gafete', foto, similitud: similitud);
      _recordar(qr, 60, AvisoGafete('Tu checada ya quedó registrada', 'Ya puedes guardar tu gafete'));
      return r;
    } on ApiError catch (e) {
      throw _recordar(qr, 8, AvisoGafete(e.mensaje, 'Usa tu rostro o tu PIN'));
    }
  }

  AvisoGafete _recordar(String qr, int segundos, AvisoGafete aviso) {
    _recientes[qr] = (DateTime.now().add(Duration(seconds: segundos)), aviso);
    return aviso;
  }
}
