package mx.com.checador.dispositivo;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.catalogo.dto.EstadoRequest;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import mx.com.checador.dispositivo.dto.CodigoVinculacionDto;
import mx.com.checador.dispositivo.dto.DispositivoDto;
import mx.com.checador.dispositivo.dto.DispositivoRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/dispositivos")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('PERM_TABLETS_ADMIN')")
public class DispositivoController {

    private final DispositivoService service;

    @GetMapping
    public ResponseEntity<ApiResponse<List<DispositivoDto>>> listar() {
        return ApiResponses.ok(service.listar());
    }

    @PostMapping
    public ResponseEntity<ApiResponse<CodigoVinculacionDto>> crear(@Valid @RequestBody DispositivoRequest req) {
        CodigoVinculacionDto r = service.crear(req);
        return ApiResponses.created(List.of("Tablet registrada. Teclea el código " + r.codigoVinculacion()
                + " en la tablet antes de 30 minutos."), r);
    }

    @PostMapping("/{id}/codigo")
    public ResponseEntity<ApiResponse<CodigoVinculacionDto>> nuevoCodigo(@PathVariable Long id) {
        CodigoVinculacionDto r = service.nuevoCodigo(id);
        return ApiResponses.ok(List.of("Código nuevo: " + r.codigoVinculacion()
                + ". La tablet anterior quedó desvinculada."), r);
    }

    @PatchMapping("/{id}/estado")
    public ResponseEntity<ApiResponse<DispositivoDto>> estado(@PathVariable Long id, @Valid @RequestBody EstadoRequest req) {
        return ApiResponses.ok(List.of(req.activo() ? "Tablet reactivada." : "Tablet desactivada y desvinculada."),
                service.cambiarEstado(id, req.activo()));
    }
}
