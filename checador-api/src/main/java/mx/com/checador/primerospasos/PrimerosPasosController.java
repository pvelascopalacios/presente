package mx.com.checador.primerospasos;

import lombok.RequiredArgsConstructor;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Guía de primeros pasos del panel: qué le falta a la empresa para empezar a checar. */
@RestController
@RequestMapping("/api/primeros-pasos")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN_RH')")
public class PrimerosPasosController {

    private final PrimerosPasosService service;

    @GetMapping
    public ResponseEntity<ApiResponse<PrimerosPasosDto>> estado() {
        return ApiResponses.ok(service.estado());
    }
}
