package mx.com.checador.usuario;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.catalogo.dto.EstadoRequest;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import mx.com.checador.usuario.dto.ContrasenaTemporalDto;
import mx.com.checador.usuario.dto.UsuarioPanelDto;
import mx.com.checador.usuario.dto.UsuarioRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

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

    @PatchMapping("/{id}/estado")
    public ResponseEntity<ApiResponse<UsuarioPanelDto>> estado(@PathVariable Long id, @Valid @RequestBody EstadoRequest req) {
        return ApiResponses.ok(List.of(req.activo() ? "Usuario reactivado." : "Usuario desactivado. Sus sesiones se cerraron."),
                service.cambiarEstado(id, req.activo()));
    }
}
