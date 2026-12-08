package mx.com.checador.portal;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.security.AlcanceService;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import mx.com.checador.portal.PortalDtos.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Lado de RH del portal del empleado: invitar, ver el acceso, quitarlo y responder aclaraciones. */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class PortalRhController {

    private final PortalAccesoService accesos;
    private final AclaracionService aclaraciones;
    private final AlcanceService alcance;

    @GetMapping("/empleados/{id}/portal")
    @PreAuthorize("hasAuthority('PERM_EMPLEADOS_PORTAL')")
    public ResponseEntity<ApiResponse<AccesoDto>> acceso(@PathVariable Long id) {
        alcance.exigir(id);
        return ApiResponses.ok(accesos.estado(id));
    }

    @PostMapping("/empleados/{id}/portal/invitacion")
    @PreAuthorize("hasAuthority('PERM_EMPLEADOS_PORTAL')")
    public ResponseEntity<ApiResponse<InvitacionCreadaDto>> invitar(@PathVariable Long id) {
        alcance.exigir(id);
        return ApiResponses.ok(List.of("Invitación lista para enviar."), accesos.invitar(id));
    }

    @DeleteMapping("/empleados/{id}/portal")
    @PreAuthorize("hasAuthority('PERM_EMPLEADOS_PORTAL')")
    public ResponseEntity<ApiResponse<Void>> quitar(@PathVariable Long id) {
        alcance.exigir(id);
        accesos.quitar(id);
        return ApiResponses.ok(List.of("Acceso al portal quitado."));
    }

    @GetMapping("/aclaraciones")
    @PreAuthorize("hasAuthority('PERM_ACLARACIONES_CONTESTAR')")
    public ResponseEntity<ApiResponse<List<AclaracionDto>>> aclaraciones(@RequestParam(required = false) String estado) {
        return ApiResponses.ok(alcance.filtrar(aclaraciones.listar(estado), AclaracionDto::empleadoId));
    }

    @PostMapping("/aclaraciones/{id}/responder")
    @PreAuthorize("hasAuthority('PERM_ACLARACIONES_CONTESTAR')")
    public ResponseEntity<ApiResponse<Void>> responder(@PathVariable Long id, @Valid @RequestBody ResponderRequest req) {
        aclaraciones.responder(id, req.respuesta());
        return ApiResponses.ok(List.of("Respuesta enviada al empleado."));
    }
}
