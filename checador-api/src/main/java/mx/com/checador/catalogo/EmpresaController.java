package mx.com.checador.catalogo;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.catalogo.dto.CuentaEmpresaDto;
import mx.com.checador.catalogo.dto.EmpresaDto;
import mx.com.checador.catalogo.dto.EmpresaRequest;
import mx.com.checador.catalogo.dto.InicioOperacionRequest;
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

    /** Plan, prueba gratis e inicio de operación (aviso de prueba y Configuración). */
    @GetMapping("/cuenta")
    @PreAuthorize("hasRole('ADMIN_RH')")
    public ResponseEntity<ApiResponse<CuentaEmpresaDto>> cuenta() {
        return ApiResponses.ok(service.cuenta());
    }

    /** Desde cuándo se cuentan faltas y horas; recalcula las jornadas afectadas. */
    @PutMapping("/inicio-operacion")
    @PreAuthorize("hasRole('ADMIN_RH')")
    public ResponseEntity<ApiResponse<CuentaEmpresaDto>> inicioOperacion(@RequestBody InicioOperacionRequest req) {
        CuentaEmpresaDto r = service.cambiarInicioOperacion(req.fecha());
        String msg = r.inicioOperacion() == null
                ? "Listo: se cuentan todos los días. Las jornadas se recalcularon."
                : "Listo: desde esa fecha se cuentan faltas y horas. Las jornadas se recalcularon.";
        return ApiResponses.ok(List.of(msg), r);
    }

    @PutMapping
    @PreAuthorize("hasRole('ADMIN_RH')")
    public ResponseEntity<ApiResponse<EmpresaDto>> actualizar(@Valid @RequestBody EmpresaRequest req) {
        return ApiResponses.ok(List.of("Datos de la empresa actualizados."), service.actualizar(req));
    }
}
