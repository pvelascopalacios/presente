package mx.com.checador.security;

import mx.com.checador.domain.seguridad.Permiso;
import mx.com.checador.domain.seguridad.Rol;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, JsonSecurityHandlers handlers,
                                                   JdbcTemplate jdbcTemplate) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(c -> { })
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/refresh", "/api/auth/logout").permitAll()
                        .requestMatchers("/api/setup", "/api/setup/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/publico/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/publico/avisos/baja").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/publico/contacto").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/consola/auth/login").permitAll()
                        .requestMatchers("/api/consola/**").hasRole(JwtService.ROL_SUPERADMIN)
                        .requestMatchers(HttpMethod.POST, "/api/contador/auth/login").permitAll()
                        .requestMatchers("/api/contador/**").hasRole(JwtService.ROL_CONTADOR_DESPACHO)
                        .requestMatchers(HttpMethod.POST, "/api/portal/auth/**").permitAll()
                        .requestMatchers("/api/portal/**").hasRole(JwtService.ROL_EMPLEADO)
                        .requestMatchers(HttpMethod.POST, "/api/kiosco/vincular").permitAll()
                        .requestMatchers("/api/kiosco/**").hasRole("DISPOSITIVO")
                        .anyRequest().authenticated())
                .oauth2ResourceServer(o -> o
                        .jwt(j -> j.jwtAuthenticationConverter(jwtAuthenticationConverter()))
                        .authenticationEntryPoint(handlers.entryPoint())
                        .accessDeniedHandler(handlers.accessDenied()))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(handlers.entryPoint())
                        .accessDeniedHandler(handlers.accessDenied()))
                .addFilterAfter(new TenantFilter(), BearerTokenAuthenticationFilter.class)
                .addFilterAfter(new DispositivoAuthFilter(jdbcTemplate), TenantFilter.class)
                .build();
    }

    /** Valida firma, emisor, vigencia y que sea token de acceso (no de renovación). */
    @Bean
    public JwtDecoder jwtDecoder(JwtService jwtService) {
        return jwtService.accessDecoder();
    }

    /**
     * El claim "rol" (ADMIN_RH…) se vuelve la autoridad ROLE_ADMIN_RH. Además, cada permiso es PERM_&lt;nombre&gt;:
     * el administrador de RH los tiene todos; el jefe de área (usuario con permisos) los de su claim "per".
     */
    private static JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter c = new JwtAuthenticationConverter();
        c.setJwtGrantedAuthoritiesConverter(jwt -> {
            List<GrantedAuthority> out = new ArrayList<>();
            String rol = jwt.getClaimAsString(JwtService.CLAIM_ROL);
            if (rol == null) {
                return out;
            }
            out.add(new SimpleGrantedAuthority("ROLE_" + rol));
            if (Rol.ADMIN_RH.name().equals(rol)) {
                for (Permiso p : Permiso.values()) {
                    out.add(new SimpleGrantedAuthority(Permiso.PREFIJO + p.name()));
                }
            } else if (Rol.JEFE_AREA.name().equals(rol)) {
                List<String> per = jwt.getClaimAsStringList(JwtService.CLAIM_PERMISOS);
                if (per != null) {
                    per.forEach(p -> out.add(new SimpleGrantedAuthority(Permiso.PREFIJO + p)));
                }
            }
            return out;
        });
        return c;
    }

    /**
     * Orígenes del panel y del portal (separados por coma en CORS_ORIGENES).
     * Acepta comodín para los subdominios de las empresas: https://*.midominio.com
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource(
            @Value("${checador.cors.origenes:http://localhost:4200}") String origenes) {
        CorsConfiguration c = new CorsConfiguration();
        c.setAllowedOriginPatterns(Arrays.stream(origenes.split(",")).map(String::trim).filter(o -> !o.isEmpty()).toList());
        c.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        c.setAllowedHeaders(List.of("Authorization", "Content-Type", DispositivoAuthFilter.HEADER));
        c.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", c);
        return source;
    }

    /** Contraseñas de usuarios y PIN de empleados. */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }
}
