package mx.com.checador.checada;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.biometria.BiometriaProperties;
import mx.com.checador.checada.dto.*;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.checada.ChecadaCorreccion;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN_RH')")
public class ChecadaController {

    private final ChecadaPanelService checadas;
    private final EnteradoService enterados;
    private final CorreccionService correcciones;
    private final ChecadaRechazadaService rechazos;
    private final BiometriaProperties biometria;

    @GetMapping("/checadas")
    @PreAuthorize("hasRole('CONTADOR') or hasAuthority('PERM_CHECADAS_VER')")
    public ResponseEntity<ApiResponse<List<ChecadaDto>>> delDia(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
            @RequestParam(required = false) Long empleadoId) {
        return ApiResponses.ok(checadas.delDia(fecha, empleadoId));
    }

    @GetMapping("/checadas/por-revisar")
    @PreAuthorize("hasAnyRole('ADMIN_RH', 'CONTADOR')")
    public ResponseEntity<ApiResponse<List<ChecadaDto>>> porRevisar() {
        return ApiResponses.ok(checadas.porRevisar());
    }

    @PutMapping("/checadas/{id}/revision")
    public ResponseEntity<ApiResponse<ChecadaDto>> revisar(@PathVariable Long id, @Valid @RequestBody RevisionRequest req) {
        return ApiResponses.ok(List.of(req.estado().name().equals("CONFIRMADA") ? "Checada confirmada." : "Checada rechazada."),
                checadas.revisar(id, req));
    }

    /** Umbrales vigentes del reconocimiento facial (se ajustan en application.yml tras la prueba piloto). */
    @GetMapping("/checadas/umbrales-rostro")
    @PreAuthorize("hasRole('CONTADOR') or hasAuthority('PERM_CHECADAS_VER')")
    public ResponseEntity<ApiResponse<UmbralesRostroDto>> umbralesRostro() {
        return ApiResponses.ok(new UmbralesRostroDto(biometria.umbralCoincidencia(), biometria.umbralDudoso(),
                biometria.umbralSuplantacion(), biometria.modelo()));
    }

    /** Checadas sin conexión que el servidor rechazó al sincronizar (por omisión, las pendientes). */
    @GetMapping("/checadas/rechazadas")
    @PreAuthorize("hasAnyRole('ADMIN_RH', 'CONTADOR')")
    public ResponseEntity<ApiResponse<List<ChecadaRechazadaDto>>> rechazadas(
            @RequestParam(required = false, defaultValue = "PENDIENTE") String estado) {
        if (!List.of("PENDIENTE", "CORREGIDA", "DESCARTADA", "TODAS").contains(estado)) {
            throw BusinessException.badRequest("Estado no válido: usa PENDIENTE, CORREGIDA, DESCARTADA o TODAS.");
        }
        return ApiResponses.ok(rechazos.listar("TODAS".equals(estado) ? null : estado));
    }

    @PutMapping("/checadas/rechazadas/{id}")
    public ResponseEntity<ApiResponse<Void>> atenderRechazada(@PathVariable Long id, @Valid @RequestBody AtenderRechazoRequest req) {
        rechazos.atender(id, req);
        return ApiResponses.ok(List.of("CORREGIDA".equals(req.estado())
                ? "Checada rechazada marcada como corregida."
                : "Checada rechazada descartada."));
    }

    @GetMapping("/checadas/verificar-cadena")
    public ResponseEntity<ApiResponse<VerificacionDto>> verificar() {
        VerificacionDto v = checadas.verificarCadena();
        String msg = v.integra()
                ? "La cadena está íntegra: " + v.total() + " checadas verificadas."
                : "Se detectó una alteración en el folio " + v.primerFolioInvalido() + ": " + v.detalle();
        return ApiResponses.ok(List.of(msg), v);
    }

    @GetMapping("/correcciones")
    @PreAuthorize("hasRole('CONTADOR') or hasAuthority('PERM_CHECADAS_VER')")
    public ResponseEntity<ApiResponse<List<CorreccionDto>>> listar(@RequestParam(required = false) ChecadaCorreccion.Estado estado) {
        return ApiResponses.ok(correcciones.listar(estado));
    }

    /** Quien puede pedir correcciones (solo de la gente a su cargo). Queda pendiente hasta que se aprueba. */
    @PostMapping("/correcciones")
    @PreAuthorize("hasAuthority('PERM_CHECADAS_PEDIR')")
    public ResponseEntity<ApiResponse<CorreccionDto>> solicitar(@Valid @RequestBody CorreccionRequest req) {
        return ApiResponses.created(List.of("Corrección registrada; queda pendiente de aprobación."), correcciones.solicitar(req));
    }

    /** Corrección de hora directa: RH, el contador o quien tenga el permiso. Queda aplicada al momento, con rastro. */
    @PostMapping("/correcciones/directa")
    @PreAuthorize("hasRole('CONTADOR') or hasAuthority('PERM_CHECADAS_CORREGIR')")
    public ResponseEntity<ApiResponse<CorreccionDto>> corregirDirecto(@Valid @RequestBody CorreccionDirectaRequest req) {
        return ApiResponses.created(List.of("Hora corregida. La checada original queda en el historial."),
                correcciones.corregirDirecto(req));
    }

    /** Correcciones con las que el trabajador dijo no estar de acuerdo y que falta aclarar. */
    @GetMapping("/correcciones/desacuerdos")
    public ResponseEntity<ApiResponse<List<DesacuerdoDto>>> desacuerdos() {
        return ApiResponses.ok(enterados.desacuerdos());
    }

    @PostMapping("/correcciones/{id}/aclarar")
    public ResponseEntity<ApiResponse<Void>> aclarar(@PathVariable Long id, @Valid @RequestBody AclaracionRequest req) {
        enterados.aclarar(id, req.aclaracion());
        return ApiResponses.ok(List.of("Aclaración registrada."));
    }

    /** Revierte una checada que salió de una corrección (solo RH). */
    @PostMapping("/checadas/{id}/revertir")
    public ResponseEntity<ApiResponse<CorreccionDto>> revertir(@PathVariable Long id, @Valid @RequestBody ReversionRequest req) {
        return ApiResponses.ok(List.of("Corrección revertida."), correcciones.revertir(id, req));
    }

    @PutMapping("/correcciones/{id}/resolver")
    @PreAuthorize("hasAuthority('PERM_CHECADAS_APROBAR')")
    public ResponseEntity<ApiResponse<CorreccionDto>> resolver(@PathVariable Long id, @Valid @RequestBody ResolucionRequest req) {
        return ApiResponses.ok(List.of(req.aprobar() ? "Corrección aprobada." : "Corrección rechazada."),
                correcciones.resolver(id, req));
    }
}
