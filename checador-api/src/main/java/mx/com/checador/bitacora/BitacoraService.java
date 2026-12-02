package mx.com.checador.bitacora;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mx.com.checador.domain.seguridad.Bitacora;
import mx.com.checador.domain.seguridad.BitacoraRepository;
import mx.com.checador.security.CurrentUserService;
import mx.com.checador.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.net.InetAddress;

/**
 * Escribe en la bitácora dentro de la transacción de quien la llama:
 * si la operación se revierte, su registro de bitácora también.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class BitacoraService {

    private final BitacoraRepository repository;
    private final CurrentUserService currentUser;
    private final ObjectMapper objectMapper;

    /** Usuario tomado del token del request. */
    public void registrar(String accion, String entidad, Object entidadId, Object antes, Object despues) {
        registrar(currentUser.usuarioIdOpcional().orElse(null), accion, entidad, entidadId, antes, despues);
    }

    /** Usuario explícito (login, cuando aún no hay token). */
    public void registrar(Long usuarioId, String accion, String entidad, Object entidadId, Object antes, Object despues) {
        Bitacora b = new Bitacora();
        b.setEmpresaId(TenantContext.require());
        b.setUsuarioId(usuarioId);
        b.setAccion(accion);
        b.setEntidad(entidad);
        b.setEntidadId(entidadId == null ? null : entidadId.toString());
        b.setAntes(json(antes));
        b.setDespues(json(despues));

        HttpServletRequest req = requestActual();
        if (req != null) {
            b.setIp(ip(req.getRemoteAddr()));
            String ua = req.getHeader("User-Agent");
            b.setUserAgent(ua == null ? null : ua.substring(0, Math.min(ua.length(), 300)));
        }
        repository.save(b);
    }

    private JsonNode json(Object valor) {
        if (valor == null) {
            return null;
        }
        try {
            return objectMapper.valueToTree(valor);
        } catch (IllegalArgumentException e) {
            log.warn("No se pudo convertir a JSON para bitácora", e);
            return null;
        }
    }

    private static HttpServletRequest requestActual() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes sra
                ? sra.getRequest() : null;
    }

    /** remoteAddr siempre es una IP literal: getByName no hace consulta DNS. */
    static InetAddress ip(String remoteAddr) {
        if (remoteAddr == null || remoteAddr.isBlank()) {
            return null;
        }
        try {
            return InetAddress.getByName(remoteAddr);
        } catch (Exception e) {
            return null;
        }
    }
}
