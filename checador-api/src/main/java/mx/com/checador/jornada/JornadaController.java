package mx.com.checador.jornada;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import mx.com.checador.domain.jornada.Alerta;
import mx.com.checador.jornada.dto.*;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@PreAuthorize("hasRole('CONTADOR') or hasAuthority('PERM_CHECADAS_VER')")
public class JornadaController {

    private final JornadaService jornadas;
    private final AlertaService alertas;
    private final PanelService panel;

    /** Jornadas por día en un rango (máx. 93 días); empleadoId opcional. */
    @GetMapping("/jornadas")
    public ResponseEntity<ApiResponse<List<JornadaDiaDto>>> listar(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) Long empleadoId) {
        return ApiResponses.ok(jornadas.listar(desde, hasta, empleadoId));
    }

    /** Resumen de la semana (lunes a domingo) que contiene la fecha, contra los límites de la LFT. */
    @GetMapping("/jornadas/semana")
    public ResponseEntity<ApiResponse<List<SemanaDto>>> semana(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
            @RequestParam(required = false) Long empleadoId) {
        return ApiResponses.ok(jornadas.semana(fecha, empleadoId));
    }

    /** Recalcula a mano (después de cambiar turnos, festivos o para corregir datos viejos). */
    @PostMapping("/jornadas/recalcular")
    @PreAuthorize("hasRole('ADMIN_RH')")
    public ResponseEntity<ApiResponse<Integer>> recalcular(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) Long empleadoId) {
        int n = jornadas.recalcularRango(desde, hasta, empleadoId);
        return ApiResponses.ok(List.of("Se recalcularon " + n + " jornadas."), n);
    }

    /** Alertas con fecha de referencia en el rango (por omisión, los últimos 30 días); estado opcional. */
    @GetMapping("/alertas")
    public ResponseEntity<ApiResponse<List<AlertaDto>>> alertas(
            @RequestParam(required = false) Alerta.Estado estado,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        LocalDate fin = hasta == null ? LocalDate.now().plusDays(1) : hasta;
        LocalDate inicio = desde == null ? fin.minusDays(31) : desde;
        return ApiResponses.ok(alertas.listar(estado, inicio, fin));
    }

    @PutMapping("/alertas/{id}/atender")
    @PreAuthorize("hasRole('ADMIN_RH')")
    public ResponseEntity<ApiResponse<AlertaDto>> atender(@PathVariable Long id,
                                                          @Valid @RequestBody AtenderAlertaRequest req) {
        return ApiResponses.ok(List.of("Alerta atendida."), alertas.atender(id, req.nota()));
    }

    /** Tablero en vivo: quién está dentro, quién no ha llegado, retardos y extra de la semana. */
    @GetMapping("/panel/en-vivo")
    public ResponseEntity<ApiResponse<EnVivoDto>> enVivo(@RequestParam(required = false) Long sucursalId) {
        return ApiResponses.ok(panel.enVivo(sucursalId));
    }
}
