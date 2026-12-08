package mx.com.checador.portal;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import mx.com.checador.portal.PortalDtos.*;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/** Lo que el empleado consulta y pide en su portal (solo sobre él mismo). */
@RestController
@RequestMapping("/api/portal/mi")
@RequiredArgsConstructor
public class PortalController {

    private final PortalService service;

    @GetMapping("/resumen")
    public ResponseEntity<ApiResponse<ResumenDto>> resumen() {
        return ApiResponses.ok(service.resumen());
    }

    @GetMapping("/dias")
    public ResponseEntity<ApiResponse<SemanaDto>> dias(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        return ApiResponses.ok(service.dias(desde, hasta));
    }

    @GetMapping("/vacaciones")
    public ResponseEntity<ApiResponse<VacacionesDto>> vacaciones() {
        return ApiResponses.ok(service.vacaciones());
    }

    @GetMapping("/solicitudes")
    public ResponseEntity<ApiResponse<List<SolicitudDto>>> solicitudes() {
        return ApiResponses.ok(service.solicitudes());
    }

    @GetMapping("/tipos")
    public ResponseEntity<ApiResponse<List<TipoDto>>> tipos() {
        return ApiResponses.ok(service.tipos());
    }

    @GetMapping("/dias-laborables")
    public ResponseEntity<ApiResponse<Integer>> diasLaborables(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        return ApiResponses.ok(service.diasLaborables(desde, hasta));
    }

    @PostMapping("/solicitudes")
    public ResponseEntity<ApiResponse<SolicitudDto>> pedir(@Valid @RequestBody PedirRequest req) {
        return ApiResponses.created(List.of("Solicitud enviada. Te avisamos aquí cuando RH la revise."), service.pedir(req));
    }

    @PostMapping("/solicitudes/{id}/cancelar")
    public ResponseEntity<ApiResponse<SolicitudDto>> cancelar(@PathVariable Long id) {
        return ApiResponses.ok(List.of("Solicitud cancelada."), service.cancelar(id));
    }

    @PostMapping("/aclaraciones")
    public ResponseEntity<ApiResponse<SolicitudDto>> aclarar(@Valid @RequestBody AclaracionRequest req) {
        return ApiResponses.created(List.of("Aclaración enviada a Recursos Humanos."), service.aclarar(req));
    }
}
