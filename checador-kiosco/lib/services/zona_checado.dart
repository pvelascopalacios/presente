import 'dart:math';

import 'ubicacion_service.dart';

/// Zona de checado (geocerca) de la sucursal, como la manda el servidor en la configuración.
/// Solo la usan los celulares; la tablet fija la ignora.
class ZonaChecado {
  final double latitud;
  final double longitud;
  final int radioM;

  /// MARCAR: se deja checar y RH la ve por revisar. BLOQUEAR: no se deja checar fuera.
  final String modo;

  const ZonaChecado({required this.latitud, required this.longitud, required this.radioM, required this.modo});

  bool get bloquea => modo == 'BLOQUEAR';

  static ZonaChecado? deJson(Object? j) {
    if (j is! Map) return null;
    final lat = (j['latitud'] as num?)?.toDouble();
    final lon = (j['longitud'] as num?)?.toDouble();
    final radio = (j['radioM'] as num?)?.toInt();
    final modo = j['modo'] as String?;
    if (lat == null || lon == null || radio == null || modo == null || modo == 'APAGADA') return null;
    return ZonaChecado(latitud: lat, longitud: lon, radioM: radio, modo: modo);
  }

  Map<String, dynamic> aJson() => {'latitud': latitud, 'longitud': longitud, 'radioM': radioM, 'modo': modo};
}

enum ResultadoZona { dentro, fuera, imprecisa, sinUbicacion }

class MedicionZona {
  final ResultadoZona resultado;
  final double? distanciaM;
  const MedicionZona(this.resultado, [this.distanciaM]);
}

/// Misma regla que el servidor: IMPRECISA si el GPS puede fallar más que el radio; FUERA si aun
/// restando el margen de error queda más lejos que el radio. Así no se acusa a nadie por un GPS malo.
MedicionZona medirZona(ZonaChecado z, EstadoUbicacion u) {
  if (!u.tiene) return const MedicionZona(ResultadoZona.sinUbicacion);
  final metros = distanciaMetros(z.latitud, z.longitud, u.latitud!, u.longitud!);
  final precision = u.precisionM ?? 0;
  if (precision > z.radioM) return MedicionZona(ResultadoZona.imprecisa, metros);
  if (metros - precision > z.radioM) return MedicionZona(ResultadoZona.fuera, metros);
  return MedicionZona(ResultadoZona.dentro, metros);
}

/// Distancia en línea recta (haversine), igual que en el servidor.
double distanciaMetros(double lat1, double lon1, double lat2, double lon2) {
  const r = 6371000.0;
  double rad(double g) => g * pi / 180;
  final dLat = rad(lat2 - lat1);
  final dLon = rad(lon2 - lon1);
  final h = sin(dLat / 2) * sin(dLat / 2) + cos(rad(lat1)) * cos(rad(lat2)) * sin(dLon / 2) * sin(dLon / 2);
  return 2 * r * asin(min(1.0, sqrt(h)));
}

/// "350 m" o "1.2 km".
String distanciaTexto(double metros) =>
    metros < 1000 ? '${metros.round()} m' : '${(metros / 1000).toStringAsFixed(metros < 10000 ? 1 : 0)} km';
