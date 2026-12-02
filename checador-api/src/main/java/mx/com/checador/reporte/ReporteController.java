package mx.com.checador.reporte;

import lombok.RequiredArgsConstructor;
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

/** Descargas (Excel o PDF). Los errores siguen respondiendo en JSON con el formato de siempre. */
@RestController
@RequestMapping("/api/reportes")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN_RH', 'CONTADOR')")
public class ReporteController {

    private final ReporteService reportes;

    /** Asistencia por empleado y por día, más las incidencias (máx. 93 días). */
    @GetMapping("/asistencia")
    @PreAuthorize("hasAnyRole('ADMIN_RH', 'JEFE_AREA', 'CONTADOR')")
    public ResponseEntity<byte[]> asistencia(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        return descarga(reportes.asistencia(desde, hasta));
    }

    /** Horas extra por semana: al doble, al triple y fuera de ley (máx. 16 semanas). */
    @GetMapping("/horas-extra")
    public ResponseEntity<byte[]> horasExtra(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        return descarga(reportes.horasExtra(desde, hasta));
    }

    /** Registro electrónico de la jornada de un empleado (art. 132 fr. XXXIV). formato: pdf (default) o xlsx. */
    @GetMapping("/registro-jornada")
    public ResponseEntity<byte[]> registroJornada(
            @RequestParam Long empleadoId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(defaultValue = "pdf") String formato) {
        return descarga(reportes.registroJornada(empleadoId, desde, hasta, formato));
    }

    /** Expediente de jornada de un empleado: desde su ingreso hasta su baja (o hoy), en PDF. */
    @GetMapping("/expediente")
    public ResponseEntity<byte[]> expediente(@RequestParam Long empleadoId) {
        return descarga(reportes.expediente(empleadoId));
    }

    /** Concentrado para nómina: un renglón por empleado con lo que se captura en la nómina (máx. 93 días). */
    @GetMapping("/concentrado-nomina")
    public ResponseEntity<byte[]> concentradoNomina(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        return descarga(reportes.concentradoNomina(desde, hasta));
    }

    /** Todas las checadas del periodo, también anuladas y por revisar, con su estado (máx. 93 días). */
    @GetMapping("/checadas")
    public ResponseEntity<byte[]> checadas(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        return descarga(reportes.checadas(desde, hasta));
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
