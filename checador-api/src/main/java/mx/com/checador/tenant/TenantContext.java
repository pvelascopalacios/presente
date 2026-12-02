package mx.com.checador.tenant;

import java.util.Optional;

/**
 * Empresa del request en curso. La fija el filtro de autenticación (a partir del JWT
 * o del token de la tablet) y se limpia al terminar el request.
 */
public final class TenantContext {

    private static final ThreadLocal<Long> EMPRESA = new ThreadLocal<>();

    private TenantContext() {
    }

    public static void set(Long empresaId) {
        EMPRESA.set(empresaId);
    }

    public static Optional<Long> get() {
        return Optional.ofNullable(EMPRESA.get());
    }

    public static Long require() {
        Long id = EMPRESA.get();
        if (id == null) {
            throw new IllegalStateException("No hay empresa en el contexto del request");
        }
        return id;
    }

    public static void clear() {
        EMPRESA.remove();
    }
}
