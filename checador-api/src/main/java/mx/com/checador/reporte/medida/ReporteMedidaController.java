package mx.com.checador.reporte.medida;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import mx.com.checador.reporte.medida.ReporteMedidaDtos.*;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.List;

/** "Reporte a tu medida": columnas, vista previa, CSV y plantillas de la empresa. */
@RestController
@RequestMapping("/api/reportes/medida")
@RequiredArgsConstructor
@PreAuthorize("hasRole('CONTADOR') or hasAuthority('PERM_REPORTES_MEDIDA')")
public class ReporteMedidaController {

    private final ReporteMedidaService service;

    @GetMapping("/columnas")
    public ResponseEntity<ApiResponse<List<ColumnaDto>>> columnas() {
        return ApiResponses.ok(service.columnas());
    }

    @PostMapping("/vista-previa")
    public ResponseEntity<ApiResponse<VistaPreviaDto>> vistaPrevia(@Valid @RequestBody GenerarRequest req) {
        return ApiResponses.ok(service.vistaPrevia(req));
    }

    @PostMapping("/csv")
    public ResponseEntity<byte[]> csv(@Valid @RequestBody GenerarRequest req) {
        ReporteMedidaService.Csv c = service.csv(req);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(c.nombre(), StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .contentLength(c.contenido().length)
                .body(c.contenido());
    }

    @GetMapping("/plantillas")
    public ResponseEntity<ApiResponse<List<PlantillaDto>>> plantillas() {
        return ApiResponses.ok(service.plantillas());
    }

    @PostMapping("/plantillas")
    public ResponseEntity<ApiResponse<PlantillaDto>> crear(@Valid @RequestBody PlantillaRequest req) {
        return ApiResponses.created(List.of("Plantilla guardada."), service.crearPlantilla(req));
    }

    @PutMapping("/plantillas/{id}")
    @PreAuthorize("hasAnyRole('ADMIN_RH', 'CONTADOR')")
    public ResponseEntity<ApiResponse<PlantillaDto>> actualizar(@PathVariable Long id, @Valid @RequestBody PlantillaRequest req) {
        return ApiResponses.ok(List.of("Plantilla actualizada."), service.actualizarPlantilla(id, req));
    }

    @DeleteMapping("/plantillas/{id}")
    @PreAuthorize("hasAnyRole('ADMIN_RH', 'CONTADOR')")
    public ResponseEntity<ApiResponse<Void>> borrar(@PathVariable Long id) {
        service.borrarPlantilla(id);
        return ApiResponses.ok(List.of("Plantilla borrada."));
    }
}
