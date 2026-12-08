package mx.com.checador.incidencia;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import mx.com.checador.domain.incidencia.Incidencia;
import mx.com.checador.incidencia.dto.*;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@PreAuthorize("hasRole('CONTADOR') or hasAuthority('PERM_INCIDENCIAS_VER')")
public class IncidenciaController {

    private final IncidenciaService incidencias;
    private final TipoIncidenciaService tipos;
    private final VacacionesService vacaciones;

    // --- Catálogo -------------------------------------------------------

    @GetMapping("/tipos-incidencia")
    public ResponseEntity<ApiResponse<List<TipoIncidenciaDto>>> tipos() {
        return ApiResponses.ok(tipos.listar());
    }

    @PostMapping("/tipos-incidencia")
    @PreAuthorize("hasRole('ADMIN_RH')")
    public ResponseEntity<ApiResponse<TipoIncidenciaDto>> crearTipo(@Valid @RequestBody TipoIncidenciaRequest req) {
        return ApiResponses.created(List.of("Tipo de incidencia creado."), tipos.crear(req));
    }

    @PutMapping("/tipos-incidencia/{id}")
    @PreAuthorize("hasRole('ADMIN_RH')")
    public ResponseEntity<ApiResponse<TipoIncidenciaDto>> actualizarTipo(@PathVariable Long id,
                                                                         @Valid @RequestBody TipoIncidenciaRequest req) {
        return ApiResponses.ok(List.of("Tipo de incidencia actualizado."), tipos.actualizar(id, req));
    }

    // --- Incidencias ----------------------------------------------------

    /** Las que se cruzan con el rango (por omisión, de hace 30 días a dentro de 90). */
    @GetMapping("/incidencias")
    public ResponseEntity<ApiResponse<List<IncidenciaDto>>> listar(
            @RequestParam(required = false) Incidencia.Estado estado,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) Long empleadoId) {
        LocalDate hoy = LocalDate.now();
        return ApiResponses.ok(incidencias.listar(estado, desde == null ? hoy.minusDays(30) : desde,
                hasta == null ? hoy.plusDays(90) : hasta, empleadoId));
    }

    /** Vista previa del formulario: días laborables del periodo para ese empleado. */
    @GetMapping("/incidencias/dias-laborables")
    public ResponseEntity<ApiResponse<Integer>> diasLaborables(
            @RequestParam Long empleadoId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        return ApiResponses.ok(incidencias.diasLaborables(empleadoId, desde, hasta));
    }

    @GetMapping("/incidencias/{id}")
    public ResponseEntity<ApiResponse<IncidenciaDto>> obtener(@PathVariable Long id) {
        return ApiResponses.ok(incidencias.obtener(id));
    }

    /** RH: queda aprobada. Jefe de área: queda solicitada para que RH la resuelva. */
    @PostMapping("/incidencias")
    @PreAuthorize("hasAuthority('PERM_INCIDENCIAS_REGISTRAR')")
    public ResponseEntity<ApiResponse<IncidenciaDto>> crear(@Valid @RequestBody IncidenciaRequest req) {
        IncidenciaDto dto = incidencias.crear(req);
        String msg = "APROBADA".equals(dto.estado())
                ? "Incidencia registrada (" + dto.diasLaborables() + " días laborables)."
                : "Solicitud enviada a Recursos Humanos (" + dto.diasLaborables() + " días laborables).";
        return ApiResponses.created(List.of(msg), dto);
    }

    @PutMapping("/incidencias/{id}/resolver")
    @PreAuthorize("hasAuthority('PERM_INCIDENCIAS_APROBAR')")
    public ResponseEntity<ApiResponse<IncidenciaDto>> resolver(@PathVariable Long id,
                                                               @Valid @RequestBody ResolverIncidenciaRequest req) {
        IncidenciaDto dto = incidencias.resolver(id, req.aprobar(), req.comentario());
        return ApiResponses.ok(List.of(req.aprobar() ? "Incidencia aprobada." : "Incidencia rechazada."), dto);
    }

    @PostMapping("/incidencias/{id}/cancelar")
    @PreAuthorize("hasAuthority('PERM_INCIDENCIAS_REGISTRAR') or hasAuthority('PERM_INCIDENCIAS_APROBAR')")
    public ResponseEntity<ApiResponse<IncidenciaDto>> cancelar(@PathVariable Long id,
                                                               @Valid @RequestBody CancelarIncidenciaRequest req) {
        return ApiResponses.ok(List.of("Incidencia cancelada."), incidencias.cancelar(id, req.motivo()));
    }

    // --- Vacaciones -----------------------------------------------------

    @GetMapping("/empleados/{id}/vacaciones")
    @PreAuthorize("hasRole('CONTADOR') or hasAuthority('PERM_INCIDENCIAS_VER') or hasAuthority('PERM_EMPLEADOS_VER')")
    public ResponseEntity<ApiResponse<VacacionesDto>> saldo(@PathVariable Long id) {
        return ApiResponses.ok(vacaciones.saldo(id));
    }

    @PostMapping("/empleados/{id}/vacaciones/ajustes")
    @PreAuthorize("hasRole('ADMIN_RH')")
    public ResponseEntity<ApiResponse<VacacionesDto>> ajustar(@PathVariable Long id,
                                                              @Valid @RequestBody AjusteVacacionesRequest req) {
        return ApiResponses.ok(List.of("Saldo de vacaciones ajustado."), vacaciones.ajustar(id, req));
    }
}
