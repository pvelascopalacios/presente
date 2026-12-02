package mx.com.checador.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import mx.com.checador.common.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Mientras el usuario tenga una contraseña temporal (claim "cpw" del token), la API solo le permite
 * lo de /api/auth/** (ver quién es, cambiar la contraseña, cerrar sesión).
 */
@Component
public class CambioPasswordInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a instanceof JwtAuthenticationToken jwt
                && Boolean.TRUE.equals(jwt.getToken().getClaimAsBoolean(JwtService.CLAIM_CAMBIAR_PASSWORD))
                && !request.getRequestURI().startsWith("/api/auth/")) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "Cambia tu contraseña temporal para continuar.");
        }
        return true;
    }
}
