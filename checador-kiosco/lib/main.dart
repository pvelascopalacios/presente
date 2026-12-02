import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:intl/date_symbol_data_local.dart';
import 'package:wakelock_plus/wakelock_plus.dart';

import 'app.dart';
import 'face/face_analyzer.dart';
import 'services/hora_sucursal.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  await initializeDateFormatting('es_MX');
  HoraSucursal.iniciar();
  await FaceAnalyzer.instance.cargarCalibracion();
  // Funciona en horizontal y vertical (sigue al equipo); pantalla siempre encendida y sin barras del sistema.
  await SystemChrome.setPreferredOrientations(DeviceOrientation.values);
  await SystemChrome.setEnabledSystemUIMode(SystemUiMode.immersiveSticky);
  await WakelockPlus.enable();
  runApp(const ChecadorApp());
}
