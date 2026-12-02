import 'package:timezone/data/latest_10y.dart' as tzdata;
import 'package:timezone/timezone.dart' as tz;

import 'estado_kiosco.dart';

/// Hora en la zona de la sucursal que manda el servidor (p. ej. America/Mexico_City),
/// sin depender de cómo esté configurada la tablet.
class HoraSucursal {
  static bool _iniciado = false;

  static void iniciar() {
    if (_iniciado) return;
    tzdata.initializeTimeZones();
    _iniciado = true;
  }

  static DateTime ahora() {
    iniciar();
    try {
      return tz.TZDateTime.now(
          tz.getLocation(EstadoKiosco.instance.zonaHoraria));
    } catch (_) {
      return DateTime.now();
    }
  }

  static String hhmm([DateTime? t]) {
    final h = t ?? ahora();
    return '${h.hour.toString().padLeft(2, '0')}:${h.minute.toString().padLeft(2, '0')}';
  }
}

/// Minutos para leer de un vistazo: "45 min", "1 h", "3 h 20 min".
String duracion(int minutos) {
  final m = minutos < 0 ? 0 : minutos;
  if (m < 60) return '$m min';
  final h = m ~/ 60;
  final r = m % 60;
  return r == 0 ? '$h h' : '$h h $r min';
}
