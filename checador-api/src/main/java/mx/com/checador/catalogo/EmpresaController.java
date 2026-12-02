package mx.com.checador.catalogo;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.catalogo.dto.EmpresaDto;
import mx.com.checador.catalogo.dto.EmpresaRequest;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Datos de la empresa: todos los del panel los leen, solo RH los cambia. */
@RestController
@RequestMapping("/api/empresa")
@RequiredArgsConstructor
public class EmpresaController {

    private final EmpresaService service;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN_RH', 'JEFE_AREA', 'CONTADOR')")
    public ResponseEntity<ApiResponse<EmpresaDto>> actual() {
        return ApiResponses.ok(service.actual());
    }

    @PutMapping
    @PreAuthorize("hasRole('ADMIN_RH')")
    public ResponseEntity<ApiResponse<EmpresaDto>> actualizar(@Valid @RequestBody EmpresaRequest req) {
        return ApiResponses.ok(List.of("Datos de la empresa actualizados."), service.actualizar(req));
    }
}
