import 'dart:convert';
import 'dart:io';

import 'package:dio/dio.dart';
import 'package:http_parser/http_parser.dart';

import '../config.dart';
import 'secure_store.dart';

/// Error con el mensaje que manda el backend (ApiResponse.messages[0]).
class ApiError implements Exception {
  final int? status;
  final String mensaje;

  /// true = no hubo respuesta del servidor (sin red); la checada va a la cola.
  final bool sinConexion;

  ApiError(this.mensaje, {this.status, this.sinConexion = false});

  @override
  String toString() => mensaje;
}

class ApiClient {
  ApiClient._();
  static final ApiClient instance = ApiClient._();

  final Dio _dio = Dio(BaseOptions(
    baseUrl: Config.apiUrl,
    connectTimeout: const Duration(seconds: 6),
    receiveTimeout: const Duration(seconds: 15),
    sendTimeout: const Duration(seconds: 15),
  ));

  Future<Options> _opciones() async {
    final token = await SecureStore.token();
    return Options(headers: {if (token != null) 'X-Dispositivo-Token': token});
  }

  Future<dynamic> get(String path) => _ejecutar(() async => _dio.get(path, options: await _opciones()));

  Future<dynamic> post(String path, Object? body) =>
      _ejecutar(() async => _dio.post(path, data: body, options: await _opciones()));

  /// multipart "datos" (JSON) + "foto" (JPEG), como lo espera /api/kiosco/checadas y /checadas/rostro.
  Future<dynamic> postChecada(String path, Map<String, dynamic> datos, File foto) {
    return _ejecutar(() async {
      final form = FormData.fromMap({
        'datos': MultipartFile.fromString(jsonEncode(datos), contentType: MediaType('application', 'json')),
        'foto': await MultipartFile.fromFile(foto.path, filename: 'foto.jpg', contentType: MediaType('image', 'jpeg')),
      });
      return _dio.post(path, data: form, options: await _opciones());
    });
  }

  Future<dynamic> _ejecutar(Future<Response> Function() fn) async {
    try {
      final r = await fn();
      final body = r.data;
      return body is Map ? body['data'] : body;
    } on DioException catch (e) {
      final resp = e.response;
      if (resp == null) {
        throw ApiError('Sin conexión con el servidor.', sinConexion: true);
      }
      final data = resp.data;
      String msg = 'Error ${resp.statusCode}';
      if (data is Map && data['messages'] is List && (data['messages'] as List).isNotEmpty) {
        msg = (data['messages'] as List).first.toString();
      }
      throw ApiError(msg, status: resp.statusCode);
    }
  }
}
