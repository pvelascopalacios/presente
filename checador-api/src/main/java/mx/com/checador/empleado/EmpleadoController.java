package mx.com.checador.empleado;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import mx.com.checador.empleado.dto.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/empleados")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN_RH')")
public class EmpleadoController {

    private final EmpleadoService service;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN_RH', 'JEFE_AREA', 'CONTADOR')")
    public ResponseEntity<ApiResponse<List<EmpleadoDto>>> buscar(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Long sucursalId,
            @RequestParam(required = false) Boolean activo) {
        return ApiResponses.ok(service.buscar(q, sucursalId, activo));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN_RH', 'JEFE_AREA', 'CONTADOR')")
    public ResponseEntity<ApiResponse<EmpleadoDto>> obtener(@PathVariable Long id) {
        return ApiResponses.ok(service.obtenerDto(id));
    }

    @PreAuthorize("hasAuthority('PERM_EMPLEADOS_EDITAR')")
    @PostMapping
    public ResponseEntity<ApiResponse<EmpleadoDto>> crear(@Valid @RequestBody EmpleadoAltaRequest req) {
        return ApiResponses.created(List.of("Empleado registrado."), service.crear(req));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_EMPLEADOS_EDITAR')")
    public ResponseEntity<ApiResponse<EmpleadoDto>> actualizar(@PathVariable Long id, @Valid @RequestBody EmpleadoRequest req) {
        return ApiResponses.ok(List.of("Datos del empleado actualizados."), service.actualizar(id, req));
    }

    /** Un año después de la baja (art. 804 LFT): borra las fotos de evidencia; las checadas se conservan. */
    @PostMapping("/{id}/depurar-fotos")
    public ResponseEntity<ApiResponse<EmpleadoDto>> depurarFotos(@PathVariable Long id) {
        return ApiResponses.ok(List.of("Fotos depuradas. Las checadas siguen en el registro."), service.depurarFotos(id));
    }

    @PostMapping("/{id}/baja")
    @PreAuthorize("hasAuthority('PERM_EMPLEADOS_EDITAR')")
    public ResponseEntity<ApiResponse<EmpleadoDto>> baja(@PathVariable Long id, @Valid @RequestBody BajaRequest req) {
        return ApiResponses.ok(List.of("Empleado dado de baja."), service.darDeBaja(id, req));
    }

    @PostMapping("/{id}/reactivar")
    @PreAuthorize("hasAuthority('PERM_EMPLEADOS_EDITAR')")
    public ResponseEntity<ApiResponse<EmpleadoDto>> reactivar(@PathVariable Long id) {
        return ApiResponses.ok(List.of("Empleado reactivado."), service.reactivar(id));
    }

    @PutMapping("/{id}/pin")
    @PreAuthorize("hasAuthority('PERM_EMPLEADOS_BIOMETRIA')")
    public ResponseEntity<ApiResponse<Void>> cambiarPin(@PathVariable Long id, @Valid @RequestBody PinRequest req) {
        service.cambiarPin(id, req.pin());
        return ApiResponses.ok(List.of("PIN actualizado."));
    }
}
