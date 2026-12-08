package mx.com.checador.security;

import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.seguridad.Rol;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.Set;

@Component
public class CurrentUserService {

    public Optional<CurrentUser> opcional() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jat && !JwtService.esPlataforma(jat.getToken())
                && !JwtService.esEmpleado(jat.getToken())) {
            Jwt jwt = jat.getToken();
            List<String> per = jwt.getClaimAsStringList(JwtService.CLAIM_PERMISOS);
            return Optional.of(new CurrentUser(
                    Long.valueOf(jwt.getSubject()),
                    JwtService.empresaId(jwt),
                    Rol.valueOf(jwt.getClaimAsString(JwtService.CLAIM_ROL)),
                    per == null ? Set.of() : Set.copyOf(per)));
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
