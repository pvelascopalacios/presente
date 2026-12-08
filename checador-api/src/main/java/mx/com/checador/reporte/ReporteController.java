package mx.com.checador.reporte;

import lombok.RequiredArgsConstructor;
import mx.com.checador.common.BusinessException;
import mx.com.checador.fiscal.FiscalDtos;
import mx.com.checador.fiscal.FiscalService;
import mx.com.checador.security.AlcanceService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

/** Descargas (Excel o PDF). Los errores siguen respondiendo en JSON con el formato de siempre. */
@RestController
@RequestMapping("/api/reportes")
@RequiredArgsConstructor
@PreAuthorize("hasRole('CONTADOR') or hasAuthority('PERM_REPORTES_VER')")
public class ReporteController {

    private final AlcanceService alcance;
    private final ReporteService reportes;
    private final FiscalService fiscal;

    /** Asistencia por empleado y por día, más las incidencias (máx. 93 días). */
    @GetMapping("/asistencia")
    public ResponseEntity<byte[]> asistencia(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) Long razonSocialId,
            @RequestParam(required = false) Long registroPatronalId,
            @RequestParam(defaultValue = "false") boolean porRegistro) {
        return nomina("asistencia", razonSocialId, registroPatronalId, porRegistro,
                (rs, rp) -> reportes.asistencia(desde, hasta, rs, rp));
    }

    /** Horas extra por semana: al doble, al triple y fuera de ley (máx. 16 semanas). */
    @GetMapping("/horas-extra")
    public ResponseEntity<byte[]> horasExtra(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) Long razonSocialId,
            @RequestParam(required = false) Long registroPatronalId,
            @RequestParam(defaultValue = "false") boolean porRegistro) {
        return nomina("horas-extra", razonSocialId, registroPatronalId, porRegistro,
                (rs, rp) -> reportes.horasExtra(desde, hasta, rs, rp));
    }

    /** Registro electrónico de la jornada de un empleado (art. 132 fr. XXXIV). formato: pdf (default) o xlsx. */
    @GetMapping("/registro-jornada")
    public ResponseEntity<byte[]> registroJornada(
            @RequestParam Long empleadoId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(defaultValue = "pdf") String formato) {
        alcance.exigir(empleadoId);
        return descarga(reportes.registroJornada(empleadoId, desde, hasta, formato));
    }

    /** Expediente de jornada de un empleado: desde su ingreso hasta su baja (o hoy), en PDF. */
    @GetMapping("/expediente")
    public ResponseEntity<byte[]> expediente(@RequestParam Long empleadoId) {
        alcance.exigir(empleadoId);
        return descarga(reportes.expediente(empleadoId));
    }

    /** Concentrado para nómina: un renglón por empleado con lo que se captura en la nómina (máx. 93 días). */
    @GetMapping("/concentrado-nomina")
    public ResponseEntity<byte[]> concentradoNomina(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) Long razonSocialId,
            @RequestParam(required = false) Long registroPatronalId,
            @RequestParam(defaultValue = "false") boolean porRegistro) {
        return nomina("concentrado-nomina", razonSocialId, registroPatronalId, porRegistro,
                (rs, rp) -> reportes.concentradoNomina(desde, hasta, rs, rp));
    }

    /** Todas las checadas del periodo, también anuladas y por revisar, con su estado (máx. 93 días). */
    @GetMapping("/checadas")
    public ResponseEntity<byte[]> checadas(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        return descarga(reportes.checadas(desde, hasta));
    }

    /** Un archivo, o un .zip con uno por registro patronal (cada uno con solo su gente). */
    private ResponseEntity<byte[]> nomina(String nombre, Long razonSocialId, Long registroPatronalId, boolean porRegistro,
                                          java.util.function.BiFunction<Long, Long, ReporteService.Archivo> generar) {
        if (!porRegistro) {
            return descarga(generar.apply(razonSocialId, registroPatronalId));
        }
        List<FiscalDtos.RegistroDto> registros = fiscal.registrosDe(razonSocialId, registroPatronalId).stream()
                .filter(FiscalDtos.RegistroDto::activo).toList();
        if (registros.isEmpty()) {
            throw BusinessException.unprocessable("No hay registros patronales dados de alta para separar el reporte.");
        }
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(out)) {
            for (FiscalDtos.RegistroDto r : registros) {
                ReporteService.Archivo a = generar.apply(null, r.registroPatronalId());
                zip.putNextEntry(new java.util.zip.ZipEntry(r.clave() + "_" + a.nombre()));
                zip.write(a.contenido());
                zip.closeEntry();
            }
        } catch (java.io.IOException e) {
            throw new IllegalStateException("No se pudo armar el .zip", e);
        }
        return descarga(new ReporteService.Archivo(nombre + "_por_registro_patronal.zip", "application/zip", out.toByteArray()));
    }

    static ResponseEntity<byte[]> descarga(ReporteService.Archivo a) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(a.nombre(), StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType(a.tipo()))
                .contentLength(a.contenido().length)
                .body(a.contenido());
    }
}
