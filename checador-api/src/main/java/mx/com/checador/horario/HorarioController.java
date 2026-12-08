package mx.com.checador.horario;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import mx.com.checador.security.AlcanceService;
import mx.com.checador.catalogo.dto.EstadoRequest;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import mx.com.checador.horario.dto.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN_RH')")
public class HorarioController {

    private final AlcanceService alcance;
    private final TurnoService turnos;
    private final AsignacionTurnoService asignaciones;
    private final DiaFestivoService festivos;

    // ----- Turnos -----

    @GetMapping("/turnos")
    @PreAuthorize("hasAnyRole('ADMIN_RH', 'JEFE_AREA', 'CONTADOR')")
    public ResponseEntity<ApiResponse<List<TurnoDto>>> listarTurnos() {
        return ApiResponses.ok(turnos.listar());
    }

    @GetMapping("/turnos/{id}")
    @PreAuthorize("hasAnyRole('ADMIN_RH', 'JEFE_AREA', 'CONTADOR')")
    public ResponseEntity<ApiResponse<TurnoDto>> obtenerTurno(@PathVariable Long id) {
        return ApiResponses.ok(turnos.obtenerDto(id));
    }

    @PostMapping("/turnos")
    public ResponseEntity<ApiResponse<TurnoDto>> crearTurno(@Valid @RequestBody TurnoRequest req) {
        TurnoResultado r = turnos.crear(req);
        return ApiResponses.created(mensajes("Turno registrado.", r.avisos()), r.turno());
    }

    @PutMapping("/turnos/{id}")
    public ResponseEntity<ApiResponse<TurnoDto>> actualizarTurno(@PathVariable Long id, @Valid @RequestBody TurnoRequest req) {
        TurnoResultado r = turnos.actualizar(id, req);
        return ApiResponses.ok(mensajes("Turno actualizado.", r.avisos()), r.turno());
    }

    @PatchMapping("/turnos/{id}/estado")
    public ResponseEntity<ApiResponse<TurnoDto>> estadoTurno(@PathVariable Long id, @Valid @RequestBody EstadoRequest req) {
        return ApiResponses.ok(List.of(req.activo() ? "Turno reactivado." : "Turno desactivado."),
                turnos.cambiarEstado(id, req.activo()));
    }

    // ----- Asignación de turno -----

    @GetMapping("/empleados/{empleadoId}/turnos")
    @PreAuthorize("hasRole('CONTADOR') or hasAuthority('PERM_EMPLEADOS_VER')")
    public ResponseEntity<ApiResponse<List<AsignacionDto>>> historial(@PathVariable Long empleadoId) {
        alcance.exigir(empleadoId);
        return ApiResponses.ok(asignaciones.historial(empleadoId));
    }

    @PostMapping("/empleados/{empleadoId}/turnos")
    @PreAuthorize("hasAuthority('PERM_TURNOS_ASIGNAR')")
    public ResponseEntity<ApiResponse<AsignacionDto>> asignar(@PathVariable Long empleadoId, @Valid @RequestBody AsignacionRequest req) {
        alcance.exigir(empleadoId);
        return ApiResponses.created(List.of("Turno asignado."), asignaciones.asignar(empleadoId, req));
    }

    // ----- Días festivos -----

    @GetMapping("/dias-festivos")
    @PreAuthorize("hasAnyRole('ADMIN_RH', 'JEFE_AREA', 'CONTADOR')")
    public ResponseEntity<ApiResponse<List<DiaFestivoDto>>> listarFestivos(@RequestParam @Min(2020) @Max(2100) int anio) {
        return ApiResponses.ok(festivos.listar(anio));
    }

    @PostMapping("/dias-festivos")
    public ResponseEntity<ApiResponse<DiaFestivoDto>> crearFestivo(@Valid @RequestBody DiaFestivoRequest req) {
        return ApiResponses.created(List.of("Día festivo registrado."), festivos.crear(req));
    }

    @PostMapping("/dias-festivos/oficiales")
    public ResponseEntity<ApiResponse<List<DiaFestivoDto>>> cargarOficiales(@RequestParam @Min(2020) @Max(2100) int anio) {
        List<DiaFestivoDto> creados = festivos.cargarOficiales(anio);
        String msg = creados.isEmpty()
                ? "Los descansos obligatorios de " + anio + " ya estaban registrados."
                : "Se registraron " + creados.size() + " descansos obligatorios de " + anio + " (art. 74 LFT).";
        return ApiResponses.ok(List.of(msg), creados);
    }

    @DeleteMapping("/dias-festivos/{id}")
    public ResponseEntity<ApiResponse<Void>> eliminarFestivo(@PathVariable Long id) {
        festivos.eliminar(id);
        return ApiResponses.ok(List.of("Día festivo eliminado."));
    }

    private static List<String> mensajes(String principal, List<String> avisos) {
        List<String> m = new ArrayList<>();
        m.add(principal);
        m.addAll(avisos);
        return m;
    }
}
