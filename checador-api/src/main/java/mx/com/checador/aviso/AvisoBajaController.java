package mx.com.checador.aviso;

import lombok.RequiredArgsConstructor;
import mx.com.checador.aviso.AvisoDtos.BajaDto;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Baja desde la liga del correo, sin sesión. El GET solo muestra de qué se va a dar de baja (los lectores de
 * correo abren las ligas por su cuenta); la baja se hace con el POST, cuando la persona confirma.
 */
@RestController
@RequestMapping("/api/publico/avisos/baja")
@RequiredArgsConstructor
public class AvisoBajaController {

    private final AvisoService service;

    @GetMapping
    public ResponseEntity<ApiResponse<BajaDto>> ver(@RequestParam("t") String token,
                                                    @RequestParam(defaultValue = "TODOS") String tipo) {
        return ApiResponses.ok(service.baja(token, tipo, false));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<BajaDto>> confirmar(@RequestParam("t") String token,
                                                          @RequestParam(defaultValue = "TODOS") String tipo) {
        return ApiResponses.ok(service.baja(token, tipo, true));
    }
}
