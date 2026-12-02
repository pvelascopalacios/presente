package mx.com.checador.setup;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/setup")
@RequiredArgsConstructor
public class SetupController {

    private final SetupService setupService;

    /** {"requerido": true} mientras no exista ninguna empresa. */
    @GetMapping("/estado")
    public ResponseEntity<ApiResponse<Map<String, Boolean>>> estado() {
        return ApiResponses.ok(Map.of("requerido", setupService.requerido()));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<Map<String, Object>>> ejecutar(@Valid @RequestBody SetupRequest req) {
        return ApiResponses.created(
                List.of("Sistema configurado. Ya puedes iniciar sesión con el correo del administrador."),
                setupService.ejecutar(req));
    }
}
