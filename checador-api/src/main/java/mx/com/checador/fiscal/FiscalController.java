package mx.com.checador.fiscal;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.catalogo.dto.EstadoRequest;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import mx.com.checador.fiscal.FiscalDtos.RazonSocialDto;
import mx.com.checador.fiscal.FiscalDtos.RazonSocialRequest;
import mx.com.checador.fiscal.FiscalDtos.RegistroDto;
import mx.com.checador.fiscal.FiscalDtos.RegistroRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Razones sociales y registros patronales: RH los administra; quien ve fichas o reportes los consulta. */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN_RH')")
public class FiscalController {

    private final FiscalService service;

    @GetMapping("/razones-sociales")
    @PreAuthorize("hasRole('CONTADOR') or hasAuthority('PERM_EMPLEADOS_VER') or hasAuthority('PERM_REPORTES_VER') or hasAuthority('PERM_ANALITICA')")
    public ResponseEntity<ApiResponse<List<RazonSocialDto>>> listar() {
        return ApiResponses.ok(service.listar());
    }

    @PostMapping("/razones-sociales")
    public ResponseEntity<ApiResponse<RazonSocialDto>> crear(@Valid @RequestBody RazonSocialRequest req) {
        return ApiResponses.created(List.of("Razón social agregada."), service.crearRazonSocial(req));
    }

    @PutMapping("/razones-sociales/{id}")
    public ResponseEntity<ApiResponse<RazonSocialDto>> actualizar(@PathVariable Long id, @Valid @RequestBody RazonSocialRequest req) {
        return ApiResponses.ok(List.of("Razón social actualizada."), service.actualizarRazonSocial(id, req));
    }

    @PatchMapping("/razones-sociales/{id}/estado")
    public ResponseEntity<ApiResponse<RazonSocialDto>> estado(@PathVariable Long id, @Valid @RequestBody EstadoRequest req) {
        return ApiResponses.ok(List.of(req.activo() ? "Razón social reactivada." : "Razón social desactivada."),
                service.estadoRazonSocial(id, req.activo()));
    }

    @PostMapping("/registros-patronales")
    public ResponseEntity<ApiResponse<RegistroDto>> crearRegistro(@Valid @RequestBody RegistroRequest req) {
        return ApiResponses.created(List.of("Registro patronal agregado."), service.crearRegistro(req));
    }

    @PutMapping("/registros-patronales/{id}")
    public ResponseEntity<ApiResponse<RegistroDto>> actualizarRegistro(@PathVariable Long id, @Valid @RequestBody RegistroRequest req) {
        return ApiResponses.ok(List.of("Registro patronal actualizado."), service.actualizarRegistro(id, req));
    }

    @PatchMapping("/registros-patronales/{id}/estado")
    public ResponseEntity<ApiResponse<RegistroDto>> estadoRegistro(@PathVariable Long id, @Valid @RequestBody EstadoRequest req) {
        return ApiResponses.ok(List.of(req.activo() ? "Registro patronal reactivado." : "Registro patronal desactivado."),
                service.estadoRegistro(id, req.activo()));
    }
}
