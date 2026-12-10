package mx.com.checador.contacto;

import lombok.RequiredArgsConstructor;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import mx.com.checador.consola.ConsolaActividadService;
import mx.com.checador.consola.ConsolaPermisos;
import mx.com.checador.consola.ConsolaPermisos.Permiso;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Solicitudes del formulario de presentechecador.mx en la consola. Ver: permiso VER. Cambiar estado o nota:
 * permiso ALTA (quien vende). Cada cambio queda en la actividad de la consola.
 */
@RestController
@RequestMapping("/api/consola/solicitudes")
@RequiredArgsConstructor
public class SolicitudesConsolaController {

    private final SolicitudesConsolaService service;
    private final ConsolaPermisos permisos;
    private final ConsolaActividadService actividad;

    @GetMapping
    public ResponseEntity<ApiResponse<List<SolicitudConsolaDto>>> listar(@AuthenticationPrincipal Jwt jwt) {
        permisos.requiere(jwt, Permiso.VER);
        return ApiResponses.ok(service.listar());
    }

    /** Para el número del menú; se consulta cada pocos minutos. */
    @GetMapping("/nuevas")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> nuevas(@AuthenticationPrincipal Jwt jwt) {
        permisos.requiere(jwt, Permiso.VER);
        return ApiResponses.ok(Map.of("nuevas", service.nuevas()));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<SolicitudConsolaDto>> actualizar(@AuthenticationPrincipal Jwt jwt,
                                                                       @PathVariable Long id,
                                                                       @RequestBody SolicitudCambio cambio) {
        Long admin = permisos.requiere(jwt, Permiso.ALTA);
        SolicitudesConsolaService.Cambio r = service.actualizar(id, cambio, admin);
        if (r.accion() != null) {
            actividad.registrar(admin, r.accion(), null, r.detalle());
        }
        return ApiResponses.ok(List.of("Guardado."), r.solicitud());
    }
}
