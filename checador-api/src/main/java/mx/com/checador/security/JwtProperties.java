package mx.com.checador.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "checador.jwt")
public record JwtProperties(String secret, int accessMinutes, int refreshDays) {
}
