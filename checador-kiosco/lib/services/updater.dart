import 'package:ota_update/ota_update.dart';
import 'package:package_info_plus/package_info_plus.dart';

import '../data/api_client.dart';

/// Revisa GET /api/kiosco/version y, si hay una versión mayor, descarga e instala el APK.
/// Android pide confirmar la instalación salvo que la app sea propietaria del dispositivo.
class Updater {
  static bool _enCurso = false;

  static Future<void> revisar() async {
    if (_enCurso) return;
    try {
      final v = await ApiClient.instance.get('/api/kiosco/version') as Map<String, dynamic>;
      final actual = int.tryParse((await PackageInfo.fromPlatform()).buildNumber) ?? 0;
      final nueva = (v['versionCode'] as num?)?.toInt() ?? 0;
      final url = v['apkUrl'] as String?;
      if (nueva <= actual || url == null || url.isEmpty) return;
      _enCurso = true;
      OtaUpdate()
          .execute(url, destinationFilename: 'checador-kiosco-$nueva.apk', sha256checksum: v['apkSha256'] as String?)
          .listen((evento) {
        if (evento.status != OtaStatus.DOWNLOADING) _enCurso = false;
      }, onError: (_) => _enCurso = false);
    } catch (_) {
      _enCurso = false;
    }
  }
}
