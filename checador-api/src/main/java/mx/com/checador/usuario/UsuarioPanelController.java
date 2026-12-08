package mx.com.checador.usuario;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.domain.seguridad.Permiso;
import mx.com.checador.catalogo.dto.EstadoRequest;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import mx.com.checador.usuario.dto.ContrasenaTemporalDto;
import mx.com.checador.usuario.dto.TitularDto;
import mx.com.checador.usuario.dto.TransferirTitularRequest;
import mx.com.checador.usuario.dto.UsuarioPanelDto;
import mx.com.checador.usuario.dto.UsuarioRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Administración de usuarios del panel. Solo RH. */
@RestController
@RequestMapping("/api/usuarios")
@PreAuthorize("hasRole('ADMIN_RH')")
@RequiredArgsConstructor
public class UsuarioPanelController {

    private final UsuarioPanelService service;

    @GetMapping
    public ResponseEntity<ApiResponse<List<UsuarioPanelDto>>> listar() {
        return ApiResponses.ok(service.listar());
    }

    /** Permisos de cada plantilla (el panel los muestra al elegir una). */
    @GetMapping("/plantillas")
    public ResponseEntity<ApiResponse<Map<String, List<String>>>> plantillas() {
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (String nombre : List.of("JEFE_AREA", "SUPERVISOR", "CONSULTA")) {
            out.put(nombre, Permiso.PLANTILLAS.get(nombre).stream().map(Enum::name).sorted().toList());
        }
        return ApiResponses.ok(out);
    }

    @PostMapping
    public ResponseEntity<ApiResponse<ContrasenaTemporalDto>> crear(@Valid @RequestBody UsuarioRequest req) {
        return ApiResponses.ok(List.of("Usuario creado. Entrégale la contraseña temporal."), service.crear(req));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<UsuarioPanelDto>> actualizar(@PathVariable Long id, @Valid @RequestBody UsuarioRequest req) {
        return ApiResponses.ok(List.of("Usuario actualizado."), service.actualizar(id, req));
    }

    @PostMapping("/{id}/restablecer")
    public ResponseEntity<ApiResponse<ContrasenaTemporalDto>> restablecer(@PathVariable Long id) {
        return ApiResponses.ok(List.of("Contraseña restablecida. Sus sesiones abiertas se cerraron."), service.restablecer(id));
    }

    @PostMapping("/{id}/desbloquear")
    public ResponseEntity<ApiResponse<UsuarioPanelDto>> desbloquear(@PathVariable Long id) {
        return ApiResponses.ok(List.of("Usuario desbloqueado."), service.desbloquear(id));
    }

    // ---- Titular de la cuenta ----

    @GetMapping("/titular")
    public ResponseEntity<ApiResponse<TitularDto>> titular() {
        return ApiResponses.ok(service.titular());
    }

    @PostMapping("/titular/transferir")
    public ResponseEntity<ApiResponse<TitularDto>> transferir(@Valid @RequestBody TransferirTitularRequest req) {
        return ApiResponses.ok(List.of("Solicitud enviada. Sigues como titular hasta que la acepte."),
                service.transferir(req.usuarioId(), req.password()));
    }

    @PostMapping("/titular/cancelar")
    public ResponseEntity<ApiResponse<TitularDto>> cancelarTransferencia() {
        return ApiResponses.ok(List.of("Transferencia cancelada."), service.cancelarTransferencia());
    }

    @PostMapping("/titular/aceptar")
    public ResponseEntity<ApiResponse<TitularDto>> aceptar() {
        return ApiResponses.ok(List.of("Ahora eres el titular de la cuenta."), service.responderTransferencia(true));
    }

    @PostMapping("/titular/rechazar")
    public ResponseEntity<ApiResponse<TitularDto>> rechazar() {
        return ApiResponses.ok(List.of("Rechazaste la titularidad."), service.responderTransferencia(false));
    }

    @PatchMapping("/{id}/estado")
    public ResponseEntity<ApiResponse<UsuarioPanelDto>> estado(@PathVariable Long id, @Valid @RequestBody EstadoRequest req) {
        return ApiResponses.ok(List.of(req.activo() ? "Usuario reactivado." : "Usuario desactivado. Sus sesiones se cerraron."),
                service.cambiarEstado(id, req.activo()));
    }
}
