package mx.com.checador.security;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;

public class DispositivoAuthentication extends AbstractAuthenticationToken {

    private final DispositivoPrincipal principal;

    public DispositivoAuthentication(DispositivoPrincipal principal) {
        super(List.of(new SimpleGrantedAuthority("ROLE_DISPOSITIVO")));
        this.principal = principal;
        setAuthenticated(true);
    }

    @Override
    public Object getCredentials() {
        return "";
    }

    @Override
    public DispositivoPrincipal getPrincipal() {
        return principal;
    }
}
