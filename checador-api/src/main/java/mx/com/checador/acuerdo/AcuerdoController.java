package mx.com.checador.acuerdo;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.acuerdo.dto.AcuerdoDto;
import mx.com.checador.acuerdo.dto.AcuerdoRequest;
import mx.com.checador.acuerdo.dto.FirmaEstadoDto;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/acuerdos")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN_RH')")
public class AcuerdoController {

    private final AcuerdoService service;

    @GetMapping
    public ResponseEntity<ApiResponse<List<AcuerdoDto>>> listar() {
        return ApiResponses.ok(service.listar());
    }

    /** Una versión no se edita: si cambia el texto se publica una versión nueva. */
    @PostMapping
    public ResponseEntity<ApiResponse<AcuerdoDto>> crear(@Valid @RequestBody AcuerdoRequest req) {
        return ApiResponses.created(List.of("Versión " + req.version() + " del acuerdo publicada."), service.crear(req));
    }

    @GetMapping("/firmas")
    public ResponseEntity<ApiResponse<List<FirmaEstadoDto>>> firmas(@RequestParam(required = false) Long versionId) {
        return ApiResponses.ok(service.firmas(versionId));
    }
}
