package mx.com.checador.portal;

import mx.com.checador.common.BusinessException;
import mx.com.checador.security.JwtService;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** El empleado de la sesión del portal (subject del token). */
final class PortalSesion {

    private PortalSesion() {
    }

    static Long empleadoId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jat && JwtService.esEmpleado(jat.getToken())) {
            return Long.valueOf(jat.getToken().getSubject());
        }
        throw BusinessException.unauthorized("Entra a tu portal para continuar.");
    }
}
