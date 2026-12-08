package mx.com.checador.movil;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.security.AlcanceService;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import mx.com.checador.movil.dto.CodigoMovilDto;
import mx.com.checador.movil.dto.MovilDto;
import mx.com.checador.movil.dto.MovilPermisoRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Checada móvil desde la ficha del empleado: permiso, código para vincular su celular y desvincular. */
@RestController
@RequestMapping("/api/empleados/{empleadoId}/movil")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('PERM_EMPLEADOS_BIOMETRIA')")
public class MovilController {

    private final AlcanceService alcance;
    private final MovilService service;

    @GetMapping
    public ResponseEntity<ApiResponse<MovilDto>> obtener(@PathVariable Long empleadoId) {
        alcance.exigir(empleadoId);
        return ApiResponses.ok(service.obtener(empleadoId));
    }

    @PutMapping
    public ResponseEntity<ApiResponse<MovilDto>> permiso(@PathVariable Long empleadoId,
                                                         @Valid @RequestBody MovilPermisoRequest req) {
        alcance.exigir(empleadoId);
        MovilDto dto = service.permiso(empleadoId, req.permitido());
        return ApiResponses.ok(List.of(dto.permitido()
                ? "Ya puede checar desde su celular. Genera el código para vincularlo."
                : "Ya no puede checar desde su celular. Su celular quedó desvinculado."), dto);
    }

    @PostMapping("/codigo")
    public ResponseEntity<ApiResponse<CodigoMovilDto>> codigo(@PathVariable Long empleadoId) {
        alcance.exigir(empleadoId);
        return ApiResponses.ok(List.of("Código generado. Si tenía otro celular, ese ya no puede checar."),
                service.nuevoCodigo(empleadoId));
    }

    @PostMapping("/desvincular")
    public ResponseEntity<ApiResponse<MovilDto>> desvincular(@PathVariable Long empleadoId) {
        alcance.exigir(empleadoId);
        return ApiResponses.ok(List.of("Celular desvinculado."), service.desvincular(empleadoId));
    }
}
