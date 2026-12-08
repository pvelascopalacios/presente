package mx.com.checador.catalogo;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.catalogo.dto.*;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Sucursales, áreas y puestos. Solo ADMIN_RH escribe; JEFE_AREA puede leer. */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN_RH')")
public class CatalogoController {

    private final SucursalService sucursales;
    private final AreaService areas;
    private final PuestoService puestos;

    // ----- Sucursales -----

    @GetMapping("/sucursales")
    @PreAuthorize("hasAnyRole('ADMIN_RH', 'JEFE_AREA', 'CONTADOR')")
    public ResponseEntity<ApiResponse<List<SucursalDto>>> listarSucursales() {
        return ApiResponses.ok(sucursales.listar());
    }

    @PostMapping("/sucursales")
    public ResponseEntity<ApiResponse<SucursalDto>> crearSucursal(@Valid @RequestBody SucursalRequest req) {
        return ApiResponses.created(List.of("Sucursal registrada."), sucursales.crear(req));
    }

    @PutMapping("/sucursales/{id}")
    public ResponseEntity<ApiResponse<SucursalDto>> actualizarSucursal(@PathVariable Long id, @Valid @RequestBody SucursalRequest req) {
        return ApiResponses.ok(List.of("Sucursal actualizada."), sucursales.actualizar(id, req));
    }

    /** Para tomar el punto de la zona de checado desde una checada real. Sin checadas con ubicación: datos null. */
    @GetMapping("/sucursales/{id}/ultima-ubicacion")
    public ResponseEntity<ApiResponse<UltimaUbicacionDto>> ultimaUbicacion(@PathVariable Long id) {
        return ApiResponses.ok(sucursales.ultimaUbicacion(id).orElse(null));
    }

    @PatchMapping("/sucursales/{id}/estado")
    public ResponseEntity<ApiResponse<SucursalDto>> estadoSucursal(@PathVariable Long id, @Valid @RequestBody EstadoRequest req) {
        return ApiResponses.ok(List.of(req.activo() ? "Sucursal reactivada." : "Sucursal dada de baja."),
                sucursales.cambiarEstado(id, req.activo()));
    }

    // ----- Áreas -----

    @GetMapping("/areas")
    @PreAuthorize("hasAnyRole('ADMIN_RH', 'JEFE_AREA', 'CONTADOR')")
    public ResponseEntity<ApiResponse<List<AreaDto>>> listarAreas() {
        return ApiResponses.ok(areas.listar());
    }

    @PostMapping("/areas")
    public ResponseEntity<ApiResponse<AreaDto>> crearArea(@Valid @RequestBody AreaRequest req) {
        return ApiResponses.created(List.of("Área registrada."), areas.crear(req));
    }

    @PutMapping("/areas/{id}")
    public ResponseEntity<ApiResponse<AreaDto>> actualizarArea(@PathVariable Long id, @Valid @RequestBody AreaRequest req) {
        return ApiResponses.ok(List.of("Área actualizada."), areas.actualizar(id, req));
    }

    @PatchMapping("/areas/{id}/estado")
    public ResponseEntity<ApiResponse<AreaDto>> estadoArea(@PathVariable Long id, @Valid @RequestBody EstadoRequest req) {
        return ApiResponses.ok(List.of(req.activo() ? "Área reactivada." : "Área dada de baja."),
                areas.cambiarEstado(id, req.activo()));
    }

    // ----- Puestos -----

    @GetMapping("/puestos")
    @PreAuthorize("hasAnyRole('ADMIN_RH', 'JEFE_AREA', 'CONTADOR')")
    public ResponseEntity<ApiResponse<List<PuestoDto>>> listarPuestos() {
        return ApiResponses.ok(puestos.listar());
    }

    @PostMapping("/puestos")
    public ResponseEntity<ApiResponse<PuestoDto>> crearPuesto(@Valid @RequestBody PuestoRequest req) {
        return ApiResponses.created(List.of("Puesto registrado."), puestos.crear(req));
    }

    @PutMapping("/puestos/{id}")
    public ResponseEntity<ApiResponse<PuestoDto>> actualizarPuesto(@PathVariable Long id, @Valid @RequestBody PuestoRequest req) {
        return ApiResponses.ok(List.of("Puesto actualizado."), puestos.actualizar(id, req));
    }

    @PatchMapping("/puestos/{id}/estado")
    public ResponseEntity<ApiResponse<PuestoDto>> estadoPuesto(@PathVariable Long id, @Valid @RequestBody EstadoRequest req) {
        return ApiResponses.ok(List.of(req.activo() ? "Puesto reactivado." : "Puesto dado de baja."),
                puestos.cambiarEstado(id, req.activo()));
    }
}
