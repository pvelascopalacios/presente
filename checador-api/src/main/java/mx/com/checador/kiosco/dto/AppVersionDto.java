package mx.com.checador.kiosco.dto;

public record AppVersionDto(int versionCode, String versionName, String apkUrl, String apkSha256, boolean obligatoria) {
}
