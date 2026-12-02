package mx.com.checador.privacidad;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import mx.com.checador.privacidad.dto.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Aviso de privacidad y revocación del consentimiento biométrico (solo RH). */
@RestController
@RequestMapping("/api/privacidad")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN_RH')")
public class PrivacidadController {

    private final PrivacidadService service;

    @GetMapping
    public ResponseEntity<ApiResponse<PrivacidadDto>> estado() {
        return ApiResponses.ok(service.estado());
    }

    /** Publica una versión nueva del aviso; la tablet pide firmarla la próxima vez que cada quien cheque. */
    @PostMapping("/aviso")
    public ResponseEntity<ApiResponse<PrivacidadDto>> publicar(@Valid @RequestBody AvisoRequest req) {
        return ApiResponses.created(List.of("Aviso publicado. Cada empleado lo firmará en la tablet la próxima vez que cheque."),
                service.publicar(req));
    }

    @GetMapping("/revocaciones")
    public ResponseEntity<ApiResponse<List<RevocacionDto>>> revocaciones(@RequestParam Long empleadoId) {
        return ApiResponses.ok(service.revocaciones(empleadoId));
    }

    /** Registra que el trabajador retiró su consentimiento: se borra su rostro y pasa a checar con PIN. */
    @PostMapping("/revocaciones")
    public ResponseEntity<ApiResponse<RevocacionDto>> revocar(@Valid @RequestBody RevocacionRequest req) {
        return ApiResponses.created(List.of("Revocación registrada. Su rostro se borró y ahora checa con PIN."),
                service.revocar(req));
    }
}
