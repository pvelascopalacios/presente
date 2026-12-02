package mx.com.checador.biometria;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "checador.app-kiosco")
public record AppKioscoProperties(int versionCode, String versionName, String apkUrl, String apkSha256, boolean obligatoria) {
}
