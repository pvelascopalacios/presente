package mx.com.checador.extra;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import mx.com.checador.extra.ExtraDtos.*;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Aprobación de horas extra: configuración (administrador) y bandeja del jefe. */
@RestController
@RequestMapping("/api/horas-extra")
@RequiredArgsConstructor
public class ExtraController {

    private final ExtraService service;

    @GetMapping("/configuracion")
    @PreAuthorize("hasAuthority('PERM_CHECADAS_VER') or hasAuthority('PERM_CHECADAS_APROBAR')")
    public ResponseEntity<ApiResponse<ConfiguracionDto>> configuracion() {
        return ApiResponses.ok(service.configuracion());
    }

    @PutMapping("/configuracion")
    @PreAuthorize("hasRole('ADMIN_RH')")
    public ResponseEntity<ApiResponse<ConfiguracionDto>> guardar(@Valid @RequestBody ConfiguracionRequest r) {
        ConfiguracionDto d = service.guardar(r.requiereAprobacion());
        return ApiResponses.ok(List.of(d.requiereAprobacion()
                ? "Listo. La extra desde el lunes de esta semana queda por aprobar."
                : "Listo. Desde el lunes de esta semana la extra vuelve a pasar completa a nómina."), d);
    }

    /** pendientes=true: por aprobar; false: ya revisadas. */
    @GetMapping
    @PreAuthorize("hasAuthority('PERM_CHECADAS_VER') or hasAuthority('PERM_CHECADAS_APROBAR')")
    public ResponseEntity<ApiResponse<List<DiaExtraDto>>> listar(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(defaultValue = "true") boolean pendientes) {
        return ApiResponses.ok(service.listar(desde, hasta, pendientes));
    }

    @PostMapping("/revisar")
    @PreAuthorize("hasAuthority('PERM_CHECADAS_APROBAR')")
    public ResponseEntity<ApiResponse<ResultadoRevisionDto>> revisar(@Valid @RequestBody RevisarRequest r) {
        ResultadoRevisionDto d = service.revisar(r);
        List<String> msg = new ArrayList<>();
        msg.add(d.revisados() == 1 ? "1 día revisado." : d.revisados() + " días revisados.");
        msg.addAll(d.omitidos());
        return ApiResponses.ok(msg, d);
    }
}
