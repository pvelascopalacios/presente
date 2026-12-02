import 'package:flutter/material.dart';

/// Colores y tipografía de Presente (verde azulado de la marca).
class Tema {
  static const fondo = Color(0xFF0B1626);
  static const superficie = Color(0xFF132238);
  static const borde = Color(0xFF22344F);
  static const bordeFuerte = Color(0xFF3A4E6B);
  static const texto = Color(0xFFF1F5F9);
  static const textoSuave = Color(0xFFC4D0DF);
  static const textoTenue = Color(0xFF9FB0C6);
  static const acento = Color(0xFF14B8A6);
  static const acentoFondo = Color(0xFF0D3B38);
  static const acentoTexto = Color(0xFF5EEAD4);
  /// Salidas: lila, para distinguirlas de las entradas de un vistazo.
  static const salida = Color(0xFFC4B5FD);
  static const salidaFondo = Color(0xFF2E1F4D);
  /// Fondo semitransparente para textos sobre la cámara.
  static const velo = Color(0xC70B1626);
  static const aviso = Color(0xFFFCD34D);
  static const avisoFondo = Color(0xFF4A3410);
  static const error = Color(0xFFF87171);

  static ThemeData get tema => ThemeData(
        brightness: Brightness.dark,
        scaffoldBackgroundColor: fondo,
        colorScheme: const ColorScheme.dark(primary: acento, surface: superficie, error: error),
        fontFamily: 'Roboto',
        useMaterial3: true,
      );

  static BoxDecoration tarjeta({Color? bordeColor, double radio = 20}) => BoxDecoration(
        color: superficie,
        borderRadius: BorderRadius.circular(radio),
        border: Border.all(color: bordeColor ?? borde),
      );

  static const titulo = TextStyle(fontSize: 44, fontWeight: FontWeight.w700, color: texto, height: 1.05);
  static const subtitulo = TextStyle(fontSize: 18, color: textoSuave, height: 1.4);
  static const etiqueta = TextStyle(fontSize: 13, color: textoTenue, letterSpacing: 1.0);
}
