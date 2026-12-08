package mx.com.checador.analitica;

import lombok.RequiredArgsConstructor;
import mx.com.checador.analitica.AnaliticaDtos.*;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Tendencias de puntualidad, retardos, faltas y horas extra por mes, sucursal y área. */
@RestController
@RequestMapping("/api/analitica")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('PERM_ANALITICA')")
public class AnaliticaController {

    private final AnaliticaService service;

    @GetMapping
    public ResponseEntity<ApiResponse<AnaliticaDto>> ver(
            @RequestParam(defaultValue = "ULTIMOS_6") Periodo periodo,
            @RequestParam(defaultValue = "SUCURSAL") Agrupar agrupar,
            @RequestParam(required = false) Long sucursalId,
            @RequestParam(required = false) Long areaId,
            @RequestParam(required = false) Long razonSocialId,
            @RequestParam(required = false) Long registroPatronalId) {
        return ApiResponses.ok(service.ver(new Filtro(periodo, agrupar, sucursalId, areaId, razonSocialId,
                registroPatronalId)));
    }
}
