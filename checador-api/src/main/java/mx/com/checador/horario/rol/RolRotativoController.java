package mx.com.checador.horario.rol;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import mx.com.checador.catalogo.dto.EstadoRequest;
import mx.com.checador.horario.rol.RolRotativoDtos.CalendarioDto;
import mx.com.checador.horario.rol.RolRotativoDtos.RolDto;
import mx.com.checador.horario.rol.RolRotativoDtos.RolRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/** Roles rotativos: RH los arma; quien asigna turnos o ve fichas puede consultarlos. */
@RestController
@RequestMapping("/api/roles-rotativos")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN_RH')")
public class RolRotativoController {

    private static final String CONSULTA =
            "hasRole('CONTADOR') or hasAuthority('PERM_EMPLEADOS_VER') or hasAuthority('PERM_TURNOS_ASIGNAR')";

    private final RolRotativoService service;

    @GetMapping
    @PreAuthorize(CONSULTA)
    public ResponseEntity<ApiResponse<List<RolDto>>> listar() {
        return ApiResponses.ok(service.listar());
    }

    @GetMapping("/{id}")
    @PreAuthorize(CONSULTA)
    public ResponseEntity<ApiResponse<RolDto>> obtener(@PathVariable Long id) {
        return ApiResponses.ok(service.obtener(id));
    }

    @GetMapping("/{id}/calendario")
    @PreAuthorize(CONSULTA)
    public ResponseEntity<ApiResponse<CalendarioDto>> calendario(
            @PathVariable Long id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(defaultValue = "7") int dias) {
        return ApiResponses.ok(service.calendario(id, desde, dias));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<RolDto>> crear(@Valid @RequestBody RolRequest req) {
        return ApiResponses.created(List.of("Rol creado. Ya puedes pasar personas a sus grupos."), service.crear(req));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<RolDto>> actualizar(@PathVariable Long id, @Valid @RequestBody RolRequest req) {
        return ApiResponses.ok(List.of("Rol actualizado. Aplica a los días que se calculen de aquí en adelante."),
                service.actualizar(id, req));
    }

    @PatchMapping("/{id}/estado")
    public ResponseEntity<ApiResponse<RolDto>> estado(@PathVariable Long id, @Valid @RequestBody EstadoRequest req) {
        return ApiResponses.ok(List.of(req.activo() ? "Rol reactivado." : "Rol desactivado."), service.cambiarEstado(id, req.activo()));
    }
}
