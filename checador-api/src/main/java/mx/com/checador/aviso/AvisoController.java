package mx.com.checador.aviso;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.aviso.AvisoDtos.*;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Avisos por correo: los de cada usuario y, para el administrador, el remitente de la empresa. */
@RestController
@RequestMapping("/api/avisos")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN_RH', 'JEFE_AREA')")
public class AvisoController {

    private final AvisoService service;

    @GetMapping("/mios")
    public ResponseEntity<ApiResponse<MisAvisosDto>> mios() {
        return ApiResponses.ok(service.mios());
    }

    @PutMapping("/mios")
    public ResponseEntity<ApiResponse<MisAvisosDto>> guardar(@Valid @RequestBody MisAvisosRequest r) {
        return ApiResponses.ok(List.of("Tus avisos quedaron guardados."), service.guardar(r));
    }

    @PostMapping("/prueba")
    public ResponseEntity<ApiResponse<Void>> prueba() {
        String correo = service.prueba();
        return ApiResponses.ok(List.of("Te mandamos un correo de prueba a " + correo + "."));
    }

    @GetMapping("/empresa")
    @PreAuthorize("hasRole('ADMIN_RH')")
    public ResponseEntity<ApiResponse<CorreoEmpresaDto>> empresa() {
        return ApiResponses.ok(service.correoEmpresa());
    }

    @PutMapping("/empresa")
    @PreAuthorize("hasRole('ADMIN_RH')")
    public ResponseEntity<ApiResponse<CorreoEmpresaDto>> guardarEmpresa(@Valid @RequestBody CorreoEmpresaRequest r) {
        return ApiResponses.ok(List.of("El remitente quedó guardado."), service.guardarCorreoEmpresa(r));
    }
}
