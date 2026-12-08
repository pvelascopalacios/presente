package mx.com.checador.configuracion;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Configuración → Prueba de vida: cuándo pide la tablet un gesto al checar con rostro. */
@RestController
@RequestMapping("/api/prueba-vida")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN_RH')")
public class PruebaVidaController {

    private final PruebaVidaService service;

    public record SucursalModo(Long sucursalId, String nombre, String modo) {
    }

    /** modo de la empresa; por sucursal, null = usa lo de la empresa. */
    public record PruebaVidaDto(String modo, List<SucursalModo> sucursales) {
    }

    public record ModoRequest(
            @NotNull(message = "Elige cuándo se pide la prueba de vida.")
            @Pattern(regexp = "APAGADA|SOSPECHA|SIEMPRE", message = "Opción no válida.") String modo) {
    }

    /** modo null = la sucursal usa lo de la empresa. */
    public record ModoSucursalRequest(
            @Pattern(regexp = "APAGADA|SOSPECHA|SIEMPRE", message = "Opción no válida.") String modo) {
    }

    @GetMapping
    public ResponseEntity<ApiResponse<PruebaVidaDto>> ver() {
        return ApiResponses.ok(service.ver());
    }

    @PutMapping
    public ResponseEntity<ApiResponse<PruebaVidaDto>> empresa(@Valid @RequestBody ModoRequest r) {
        return ApiResponses.ok(List.of("Guardado. Las tablets lo toman en unos minutos."), service.empresa(r.modo()));
    }

    @PutMapping("/sucursales/{id}")
    public ResponseEntity<ApiResponse<PruebaVidaDto>> sucursal(@PathVariable Long id, @Valid @RequestBody ModoSucursalRequest r) {
        return ApiResponses.ok(List.of("Guardado. Las tablets de la sucursal lo toman en unos minutos."),
                service.sucursal(id, r.modo()));
    }
}
