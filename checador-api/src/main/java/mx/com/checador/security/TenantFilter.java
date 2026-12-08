package mx.com.checador.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import mx.com.checador.tenant.TenantContext;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Después de validar el Bearer, toma la empresa del token y la deja en TenantContext.
 * Siempre limpia al final, aunque el request no tenga token.
 * No es @Component a propósito: solo vive dentro de la cadena de Spring Security.
 */
public class TenantFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth instanceof JwtAuthenticationToken jat) {
                if (JwtService.esPlataforma(jat.getToken())) {
                    // Superadministrador o contador eligiendo empresa: no tienen empresa; solo su propia API.
                    if (!request.getRequestURI().startsWith(JwtService.prefijoPlataforma(jat.getToken()))) {
                        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                        response.setContentType("application/json;charset=UTF-8");
                        response.getWriter().write(
                                "{\"ok\":false,\"messages\":[\"Esta sesión no sirve para el panel de una empresa.\"]}");
                        return;
                    }
                } else if (JwtService.esEmpleado(jat.getToken())
                        && !request.getRequestURI().startsWith("/api/portal/")) {
                    // El token del portal del empleado no sirve para nada del panel.
                    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                    response.setContentType("application/json;charset=UTF-8");
                    response.getWriter().write("{\"ok\":false,\"messages\":[\"Esta sesión es del portal del empleado.\"]}");
                    return;
                } else {
                    TenantContext.set(JwtService.empresaId(jat.getToken()));
                }
            }
            chain.doFilter(request, response);
        } finally {
            TenantContext.clear();
        }
    }
}
