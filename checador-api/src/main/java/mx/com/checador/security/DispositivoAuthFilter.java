package mx.com.checador.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import mx.com.checador.common.Hashes;
import mx.com.checador.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * Autentica la tablet (o el celular personal) con el encabezado X-Dispositivo-Token (solo en /api/kiosco/**).
 * Se busca por el SHA-256 del token; el token en claro nunca se guarda.
 * Va después de TenantFilter, que limpia TenantContext al terminar el request.
 */
public class DispositivoAuthFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Dispositivo-Token";

    private final JdbcTemplate jdbcTemplate;

    public DispositivoAuthFilter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/kiosco/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String token = request.getHeader(HEADER);
        if (token != null && !token.isBlank()) {
            List<Map<String, Object>> filas = jdbcTemplate.queryForList(
                    "SELECT dispositivo_id, empresa_id, sucursal_id, codigo, activo, empleado_id, tipo FROM auth_dispositivo_por_token(?)",
                    Hashes.sha256Hex(token.trim()));
            if (!filas.isEmpty() && Boolean.TRUE.equals(filas.get(0).get("activo"))) {
                Map<String, Object> f = filas.get(0);
                DispositivoPrincipal p = new DispositivoPrincipal(
                        ((Number) f.get("dispositivo_id")).longValue(),
                        ((Number) f.get("empresa_id")).longValue(),
                        ((Number) f.get("sucursal_id")).longValue(),
                        (String) f.get("codigo"),
                        f.get("empleado_id") == null ? null : ((Number) f.get("empleado_id")).longValue(),
                        f.get("tipo") == null ? "TABLET" : (String) f.get("tipo"));
                SecurityContext ctx = SecurityContextHolder.createEmptyContext();
                ctx.setAuthentication(new DispositivoAuthentication(p));
                SecurityContextHolder.setContext(ctx);
                TenantContext.set(p.empresaId());
            }
        }
        chain.doFilter(request, response);
    }
}
