import 'dart:async';

import 'package:flutter/foundation.dart';

import '../data/secure_store.dart';
import 'zona_checado.dart';

/// Últimas checadas que se muestran en la pantalla principal.
class ChecadaReciente {
  final String nombre;
  final String tipo; // ENTRADA / SALIDA / PENDIENTE
  final String hora;
  final String estado;

  /// Folio del servidor (null si quedó en cola): evita repetir la misma checada en la lista.
  final String? folio;

  /// RH la debe revisar (salida sin entrada o repetida): el estado se pinta en ámbar.
  final bool revisar;

  ChecadaReciente(this.nombre, this.tipo, this.hora, this.estado, {this.folio, this.revisar = false});
}

/// Estado compartido de la app (conexión, cola, configuración del servidor).
/// [personal] = celular de un empleado con checada móvil; si no, tablet de sucursal.
class EstadoKiosco extends ChangeNotifier {
  EstadoKiosco._();
  static final EstadoKiosco instance = EstadoKiosco._();

  bool enLinea = false;
  int pendientes = 0;
  String codigoDispositivo = '';
  String sucursal = '';
  String zonaHoraria = 'America/Mexico_City';
  double umbralCoincidencia = 0.50;
  double umbralDudoso = 0.38;
  double umbralSuplantacion = 0.50;
  int heartbeatSegundos = 60;
  int plantillasSegundos = 300;
  String versionApp = '';

  /// TABLET, CUADRILLA o PERSONAL. Lo decide el código con que se vinculó el equipo.
  String modo = 'TABLET';
  int? empleadoId;
  String numeroEmpleado = '';
  String empleado = '';
  String metodoChecada = 'FACIAL';

  /// Prueba de vida al checar con rostro: APAGADA, SOSPECHA (si algo se ve raro) o SIEMPRE.
  /// Con un servidor anterior que no la manda, queda apagada como siempre había sido.
  String pruebaVida = 'APAGADA';

  /// Zona de checado de la sucursal (solo celulares). Null = apagada, sin punto o servidor anterior.
  ZonaChecado? zona;

  /// Celular: RH lo desvinculó, lo desactivó o quitó el permiso (el servidor ya no lo acepta).
  bool desvinculado = false;

  bool get personal => modo == 'PERSONAL';

  /// Celular de cuadrilla: va con un equipo de trabajo; checan todos los de su sucursal.
  bool get cuadrilla => modo == 'CUADRILLA';

  /// Celular (personal o de cuadrilla): no se fija en pantalla y cada checada lleva ubicación.
  bool get movil => personal || cuadrilla;

  /// La empresa permite checar con gafete (tablets y celulares de cuadrilla).
  bool gafeteActivo = false;

  /// Datos guardados al vincular (sirven sin red, antes de bajar la configuración).
  void aplicarInfo(Map<String, dynamic>? info) {
    if (info == null) return;
    codigoDispositivo = info['codigo'] as String? ?? codigoDispositivo;
    sucursal = info['sucursal'] as String? ?? sucursal;
    modo = info['modo'] as String? ?? 'TABLET';
    empleadoId = (info['empleadoId'] as num?)?.toInt();
    numeroEmpleado = info['numeroEmpleado'] as String? ?? '';
    empleado = info['empleado'] as String? ?? '';
  }
  /// La zona guardada en el último arranque con red (para revisarla aunque hoy no haya señal).
  void aplicarZonaGuardada(Map<String, dynamic>? j) {
    zona = ZonaChecado.deJson(j);
  }

  final List<ChecadaReciente> recientes = [];

  void aplicarConfiguracion(Map<String, dynamic> c) {
    codigoDispositivo = c['codigoDispositivo'] as String? ?? codigoDispositivo;
    sucursal = c['sucursal'] as String? ?? sucursal;
    zonaHoraria = c['zonaHoraria'] as String? ?? zonaHoraria;
    umbralCoincidencia = (c['umbralCoincidencia'] as num?)?.toDouble() ?? umbralCoincidencia;
    umbralDudoso = (c['umbralDudoso'] as num?)?.toDouble() ?? umbralDudoso;
    umbralSuplantacion = (c['umbralSuplantacion'] as num?)?.toDouble() ?? umbralSuplantacion;
    heartbeatSegundos = (c['heartbeatSegundos'] as num?)?.toInt() ?? heartbeatSegundos;
    plantillasSegundos = (c['plantillasSegundos'] as num?)?.toInt() ?? plantillasSegundos;
    // Servidores anteriores no mandan el modo: se conserva el de la vinculación.
    modo = c['modo'] as String? ?? modo;
    empleadoId = (c['empleadoId'] as num?)?.toInt() ?? empleadoId;
    numeroEmpleado = c['numeroEmpleado'] as String? ?? numeroEmpleado;
    empleado = c['empleado'] as String? ?? empleado;
    metodoChecada = c['metodoChecada'] as String? ?? metodoChecada;
    pruebaVida = c['pruebaVida'] as String? ?? pruebaVida;
    gafeteActivo = c['gafeteActivo'] as bool? ?? false;
    // Servidores anteriores no mandan la llave: se conserva lo que había.
    if (c.containsKey('zona')) {
      zona = ZonaChecado.deJson(c['zona']);
      unawaited(SecureStore.guardarZona(zona?.aJson()).catchError((_) {}));
    }
    desvinculado = false;
    notifyListeners();
  }

  void conexion(bool v) {
    if (v != enLinea) {
      enLinea = v;
      notifyListeners();
    }
  }

  void marcarDesvinculado() {
    if (!desvinculado) {
      desvinculado = true;
      notifyListeners();
    }
  }

  /// El servidor volvió a aceptar al equipo (por ejemplo, la empresa pagó y RH la reactivó).
  void marcarVinculado() {
    if (desvinculado) {
      desvinculado = false;
      notifyListeners();
    }
  }

  void cola(int n) {
    pendientes = n;
    notifyListeners();
  }

  /// Cuándo se registró la última checada en este equipo (para actualizar sin interrumpir a nadie).
  DateTime? ultimaChecada;

  void agregarReciente(ChecadaReciente c) {
    ultimaChecada = DateTime.now();
    // Doble toque: el servidor devuelve la misma checada (mismo folio); no se repite en la lista.
    if (c.folio != null && recientes.any((r) => r.folio == c.folio)) return;
    recientes.insert(0, c);
    if (recientes.length > 3) recientes.removeLast();
    notifyListeners();
  }
}
