package mx.com.checador.gafete;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import mx.com.checador.common.BusinessException;
import mx.com.checador.gafete.GafeteDtos.*;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Gafetes con QR: activarlos, credenciales en PDF, reponer un gafete y la foto de la credencial. */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class GafeteController {

    private final GafeteService service;

    @GetMapping("/gafetes/configuracion")
    @PreAuthorize("hasAnyRole('ADMIN_RH', 'JEFE_AREA')")
    public ResponseEntity<ApiResponse<ConfiguracionDto>> configuracion() {
        return ApiResponses.ok(new ConfiguracionDto(service.activo()));
    }

    @PutMapping("/gafetes/configuracion")
    @PreAuthorize("hasRole('ADMIN_RH')")
    public ResponseEntity<ApiResponse<ConfiguracionDto>> guardar(@Valid @RequestBody ConfiguracionRequest r) {
        ConfiguracionDto d = service.guardar(r.activo());
        return ApiResponses.ok(List.of(d.activo()
                ? "Listo. Imprime las credenciales en Empleados → Credenciales; las tablets las reconocen en unos minutos."
                : "Listo. Los gafetes ya no checan; rostro y PIN siguen igual."), d);
    }

    /** PDF carta con 10 credenciales por hoja. */
    @PostMapping("/gafetes/credenciales")
    @PreAuthorize("hasAuthority('PERM_EMPLEADOS_EDITAR')")
    public ResponseEntity<byte[]> credenciales(@Valid @RequestBody CredencialesRequest r) {
        return pdf("credenciales.pdf", service.credenciales(r));
    }

    @GetMapping("/empleados/{id}/gafete")
    @PreAuthorize("hasAnyRole('ADMIN_RH', 'JEFE_AREA')")
    public ResponseEntity<ApiResponse<GafeteEmpleadoDto>> estado(@PathVariable Long id) {
        return ApiResponses.ok(service.estado(id));
    }

    /** Credencial de un solo empleado (la crea si aún no tiene gafete). */
    @PostMapping("/empleados/{id}/credencial")
    @PreAuthorize("hasAuthority('PERM_EMPLEADOS_EDITAR')")
    public ResponseEntity<byte[]> credencial(@PathVariable Long id) {
        return pdf("credencial.pdf", service.credenciales(new CredencialesRequest(List.of(id), null)));
    }

    @PostMapping("/empleados/{id}/gafete/reponer")
    @PreAuthorize("hasAuthority('PERM_EMPLEADOS_EDITAR')")
    public ResponseEntity<ApiResponse<GafeteEmpleadoDto>> reponer(@PathVariable Long id) {
        GafeteService.Vigente v = service.reponer(id);
        return ApiResponses.ok(List.of("Gafete " + v.version() + " creado. El anterior ya no checa. Imprime la credencial nueva."),
                service.estado(id));
    }

    /** multipart "foto" (JPG, máx. 2 MB). */
    @PostMapping(value = "/empleados/{id}/foto-credencial", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('PERM_EMPLEADOS_EDITAR')")
    public ResponseEntity<ApiResponse<GafeteEmpleadoDto>> subirFoto(@PathVariable Long id,
                                                                    @RequestPart("foto") MultipartFile foto) {
        try {
            return ApiResponses.ok(List.of("Foto guardada."), service.subirFoto(id, foto.getBytes()));
        } catch (IOException e) {
            throw BusinessException.badRequest("No se pudo leer la foto.");
        }
    }

    @PostMapping("/empleados/{id}/foto-credencial/desde-checada")
    @PreAuthorize("hasAuthority('PERM_EMPLEADOS_EDITAR')")
    public ResponseEntity<ApiResponse<GafeteEmpleadoDto>> fotoDesdeChecada(@PathVariable Long id) {
        return ApiResponses.ok(List.of("Se tomó la foto de su checada más reciente."), service.fotoDesdeChecada(id));
    }

    @DeleteMapping("/empleados/{id}/foto-credencial")
    @PreAuthorize("hasAuthority('PERM_EMPLEADOS_EDITAR')")
    public ResponseEntity<ApiResponse<GafeteEmpleadoDto>> quitarFoto(@PathVariable Long id) {
        return ApiResponses.ok(List.of("Foto quitada."), service.quitarFoto(id));
    }

    private static ResponseEntity<byte[]> pdf(String nombre, byte[] contenido) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(nombre, StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(contenido.length)
                .body(contenido);
    }
}
