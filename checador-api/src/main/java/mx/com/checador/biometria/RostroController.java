package mx.com.checador.biometria;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.security.AlcanceService;
import mx.com.checador.biometria.dto.BorrarRostroRequest;
import mx.com.checador.biometria.dto.CodigoEnrolamientoDto;
import mx.com.checador.biometria.dto.RostroEstadoDto;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/empleados/{empleadoId}/rostro")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('PERM_EMPLEADOS_BIOMETRIA')")
public class RostroController {

    private final AlcanceService alcance;
    private final RostroService service;

    @GetMapping
    public ResponseEntity<ApiResponse<RostroEstadoDto>> estado(@PathVariable Long empleadoId) {
        alcance.exigir(empleadoId);
        return ApiResponses.ok(service.estado(empleadoId));
    }

    @PostMapping("/codigo")
    public ResponseEntity<ApiResponse<CodigoEnrolamientoDto>> codigo(@PathVariable Long empleadoId) {
        alcance.exigir(empleadoId);
        CodigoEnrolamientoDto r = service.generarCodigo(empleadoId);
        return ApiResponses.created(List.of("Código " + r.codigo() + ": tecléalo en la tablet en los próximos minutos."), r);
    }

    /** Usar POST con motivo en vez de DELETE con cuerpo (algunos clientes no lo envían). */
    @PostMapping("/borrar")
    public ResponseEntity<ApiResponse<RostroEstadoDto>> borrar(@PathVariable Long empleadoId,
                                                               @Valid @RequestBody BorrarRostroRequest req) {
        alcance.exigir(empleadoId);
        return ApiResponses.ok(List.of("Plantillas de rostro borradas; el empleado checará con PIN."),
                service.borrar(empleadoId, req.motivo()));
    }
}
