package mx.com.checador.empleado.importacion;

import lombok.RequiredArgsConstructor;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import mx.com.checador.empleado.importacion.dto.ResultadoImportacionDto;
import mx.com.checador.empleado.importacion.dto.RevisionImportacionDto;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

/** Alta masiva de empleados: plantilla, revisión (sin guardar) e importación. */
@RestController
@RequestMapping("/api/empleados/importacion")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN_RH')")
public class ImportacionEmpleadosController {

    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private final ImportacionEmpleadosService service;

    @GetMapping("/plantilla")
    public ResponseEntity<byte[]> plantilla() {
        byte[] contenido = service.plantilla();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("plantilla-empleados.xlsx", StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType(XLSX))
                .contentLength(contenido.length)
                .body(contenido);
    }

    @PostMapping(value = "/revisar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<RevisionImportacionDto>> revisar(@RequestParam("archivo") MultipartFile archivo) {
        return ApiResponses.ok(service.revisar(archivo));
    }

    @PostMapping(value = "/importar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<ResultadoImportacionDto>> importar(@RequestParam("archivo") MultipartFile archivo) {
        ResultadoImportacionDto r = service.importar(archivo);
        return ApiResponses.ok(List.of(r.agregados() == 1 ? "1 empleado agregado." : r.agregados() + " empleados agregados."), r);
    }
}
