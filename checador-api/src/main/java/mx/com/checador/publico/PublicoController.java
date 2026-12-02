package mx.com.checador.publico;

import lombok.RequiredArgsConstructor;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Sin sesión: la pantalla de entrar muestra el nombre de la empresa según el subdominio. */
@RestController
@RequestMapping("/api/publico")
@RequiredArgsConstructor
public class PublicoController {

    private final PublicoService service;

    @GetMapping("/aviso")
    public ResponseEntity<ApiResponse<AvisoPublicoDto>> aviso(@RequestParam String clave) {
        return ApiResponses.ok(service.aviso(clave.trim().toLowerCase()));
    }

    @GetMapping("/empresa")
    public ResponseEntity<ApiResponse<EmpresaPublicaDto>> empresa(@RequestParam String clave) {
        return ApiResponses.ok(service.empresa(clave.trim().toLowerCase()));
    }
}
