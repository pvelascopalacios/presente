package mx.com.checador.dispositivo;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** PIN para salir del modo kiosco en las tablets (solo administradores de RH). */
@RestController
@RequestMapping("/api/dispositivos/salida-kiosco")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN_RH')")
public class SalidaKioscoController {

    private final SalidaKioscoService service;

    public record PinRequest(@NotBlank String pin) {
    }

    @GetMapping
    public ResponseEntity<ApiResponse<SalidaKioscoService.EstadoDto>> estado() {
        return ApiResponses.ok(service.estado());
    }

    @PutMapping
    public ResponseEntity<ApiResponse<SalidaKioscoService.EstadoDto>> guardar(@Valid @RequestBody PinRequest r) {
        return ApiResponses.ok(List.of("PIN guardado. Las tablets lo reciben en unos minutos."), service.guardar(r.pin()));
    }

    @DeleteMapping
    public ResponseEntity<ApiResponse<SalidaKioscoService.EstadoDto>> quitar() {
        return ApiResponses.ok(List.of("PIN quitado. Las tablets ya no se pueden sacar del modo kiosco."), service.quitar());
    }
}
