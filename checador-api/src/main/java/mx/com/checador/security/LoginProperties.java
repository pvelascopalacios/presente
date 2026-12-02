package mx.com.checador.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "checador.login")
public record LoginProperties(int maxIntentos, int bloqueoMinutos) {
}
