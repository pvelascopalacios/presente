package mx.com.checador.portal;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import mx.com.checador.portal.PortalDtos.*;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Entrar al portal del empleado y activar la invitación (públicos). */
@RestController
@RequestMapping("/api/portal/auth")
@RequiredArgsConstructor
public class PortalAuthController {

    private final PortalAuthService service;

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<SesionDto>> login(@Valid @RequestBody LoginRequest req) {
        return ApiResponses.ok(service.login(req));
    }

    @PostMapping("/invitacion")
    public ResponseEntity<ApiResponse<InvitacionDto>> invitacion(@Valid @RequestBody InvitacionRequest req) {
        return ApiResponses.ok(service.verInvitacion(req));
    }

    @PostMapping("/activar")
    public ResponseEntity<ApiResponse<SesionDto>> activar(@Valid @RequestBody ActivarRequest req) {
        return ApiResponses.ok(java.util.List.of("¡Listo! Ya puedes entrar a tu portal."), service.activar(req));
    }
}
