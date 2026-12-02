package mx.com.checador.security;

import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.seguridad.Rol;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class CurrentUserService {

    public Optional<CurrentUser> opcional() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jat && !JwtService.esPlataforma(jat.getToken())) {
            Jwt jwt = jat.getToken();
            return Optional.of(new CurrentUser(
                    Long.valueOf(jwt.getSubject()),
                    JwtService.empresaId(jwt),
                    Rol.valueOf(jwt.getClaimAsString(JwtService.CLAIM_ROL))));
        }
        return Optional.empty();
    }

    public CurrentUser requerido() {
        return opcional().orElseThrow(() -> BusinessException.unauthorized("Inicia sesión para continuar."));
    }

    public Optional<Long> usuarioIdOpcional() {
        return opcional().map(CurrentUser::usuarioId);
    }
}
