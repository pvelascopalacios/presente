package mx.com.checador.kiosco;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import mx.com.checador.checada.ChecadaRechazadaService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.kiosco.dto.*;
import mx.com.checador.security.DispositivoPrincipal;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.InetAddress;
import java.util.List;

/**
 * API de la tablet y del celular personal (checada móvil).
 * Todo excepto /vincular requiere el encabezado X-Dispositivo-Token.
 */
@RestController
@RequestMapping("/api/kiosco")
@RequiredArgsConstructor
public class KioscoController {

    private final KioscoService service;
    private final KioscoRostroService rostros;
    private final ChecadaRechazadaService rechazos;
    private final mx.com.checador.checada.EnteradoService enterados;

    @PostMapping("/vincular")
    public ResponseEntity<ApiResponse<VinculacionDto>> vincular(@Valid @RequestBody VincularRequest req) {
        VinculacionDto v = service.vincular(req);
        return ApiResponses.ok(List.of("TABLET".equals(v.modo()) ? "Tablet vinculada." : "Celular vinculado."), v);
    }

    @PostMapping("/heartbeat")
    public ResponseEntity<ApiResponse<Void>> heartbeat(@AuthenticationPrincipal DispositivoPrincipal d,
                                                       @Valid @RequestBody HeartbeatRequest req) {
        service.heartbeat(d, req);
        return ApiResponses.ok(List.of("Estado recibido."));
    }

    @GetMapping("/empleados/{numero}")
    public ResponseEntity<ApiResponse<EmpleadoKioscoDto>> identificar(@AuthenticationPrincipal DispositivoPrincipal d,
            @PathVariable @Pattern(regexp = "^[0-9]{1,8}$") String numero) {
        return ApiResponses.ok(service.identificar(d, numero));
    }

    /** multipart: "datos" (JSON, ChecadaKioscoRequest) + "foto" (JPEG, máx. 2 MB). */
    @PostMapping(value = "/checadas", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<ChecadaResultadoDto>> checar(@AuthenticationPrincipal DispositivoPrincipal d,
                                                                   @Valid @RequestPart("datos") ChecadaKioscoRequest datos,
                                                                   @RequestPart(value = "foto", required = false) MultipartFile foto) {
        byte[] jpeg = bytes(foto);
        try {
            ChecadaResultadoDto r = service.checarConPin(d, datos, jpeg);
            return ApiResponses.ok(List.of(mensaje(r)), r);
        } catch (BusinessException ex) {
            if (datos.sinConexion() && seDescarta(ex)) {
                guardarRechazo(() -> rechazos.registrar(d, "PIN", datos.offlineUuid(), null, datos.numeroEmpleado(), datos.tsDispositivo(), ex, jpeg));
            }
            throw ex;
        }
    }

    /** multipart: "datos" (JSON, ChecadaFacialRequest) + "foto" (JPEG del momento del reconocimiento). */
    @PostMapping(value = "/checadas/rostro", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<ChecadaResultadoDto>> checarRostro(@AuthenticationPrincipal DispositivoPrincipal d,
                                                                         @Valid @RequestPart("datos") ChecadaFacialRequest datos,
                                                                         @RequestPart(value = "foto", required = false) MultipartFile foto) {
        byte[] jpeg = bytes(foto);
        try {
            ChecadaResultadoDto r = service.checarConRostro(d, datos, jpeg);
            if (!r.duplicada()) {
                guardarRechazo(() -> rostros.aprender(d, datos)); // aprender nunca cambia la respuesta
            }
            return ApiResponses.ok(List.of(mensaje(r)), r);
        } catch (BusinessException ex) {
            if (datos.sinConexion() && seDescarta(ex)) {
                guardarRechazo(() -> rechazos.registrar(d, "FACIAL", datos.offlineUuid(), datos.empleadoId(), null, datos.tsDispositivo(), ex, jpeg));
            }
            throw ex;
        }
    }

    @GetMapping("/configuracion")
    public ResponseEntity<ApiResponse<ConfiguracionKioscoDto>> configuracion(@AuthenticationPrincipal DispositivoPrincipal d) {
        return ApiResponses.ok(rostros.configuracion(d));
    }

    @GetMapping("/plantillas")
    public ResponseEntity<ApiResponse<PlantillasDto>> plantillas(@AuthenticationPrincipal DispositivoPrincipal d) {
        return ApiResponses.ok(rostros.plantillas(d));
    }

    @PostMapping("/enrolamiento/verificar")
    public ResponseEntity<ApiResponse<EnrolamientoInfoDto>> verificarEnrolamiento(@Valid @RequestBody CodigoEnrolamientoRequest req) {
        return ApiResponses.ok(rostros.verificarCodigo(req.codigo()));
    }

    @PostMapping("/enrolamiento")
    public ResponseEntity<ApiResponse<Void>> enrolar(@AuthenticationPrincipal DispositivoPrincipal d,
                                                     @Valid @RequestBody EnrolamientoRequest req) {
        rostros.completarEnrolamiento(d, req);
        return ApiResponses.ok(List.of("Rostro registrado. Desde ahora puedes checar solo con mirar a la cámara."));
    }

    @GetMapping("/version")
    public ResponseEntity<ApiResponse<AppVersionDto>> version() {
        return ApiResponses.ok(rostros.version());
    }

    /** El trabajador responde, justo después de checar, si está de acuerdo con una corrección de su hora. */
    @PostMapping("/correcciones/{id}/enterado")
    public ResponseEntity<ApiResponse<Void>> enterado(@AuthenticationPrincipal DispositivoPrincipal d, @PathVariable Long id,
                                                      @Valid @RequestBody mx.com.checador.checada.dto.EnteradoRequest req) {
        enterados.responder(d.dispositivoId(), id, req.empleadoId(), req.deAcuerdo());
        return ApiResponses.ok(List.of(req.deAcuerdo() ? "Gracias, quedó registrado." : "Registrado. Recursos Humanos lo revisará contigo."));
    }

    @GetMapping("/acuerdo")
    public ResponseEntity<ApiResponse<AcuerdoKioscoDto>> acuerdo(@AuthenticationPrincipal DispositivoPrincipal d) {
        return ApiResponses.ok(service.acuerdoVigente(d)
                .orElseThrow(() -> BusinessException.notFound("No hay un acuerdo vigente.")));
    }

    @PostMapping("/acuerdo/firmar")
    public ResponseEntity<ApiResponse<Void>> firmar(@AuthenticationPrincipal DispositivoPrincipal d,
                                                    @Valid @RequestBody FirmaKioscoRequest req, HttpServletRequest http) {
        InetAddress ip;
        try {
            ip = InetAddress.getByName(http.getRemoteAddr());
        } catch (Exception e) {
            ip = null;
        }
        service.firmarAcuerdo(d, req, ip, http.getHeader("User-Agent"));
        return ApiResponses.ok(List.of("Acuerdo firmado. Recibirás una copia con Recursos Humanos."));
    }

    private static byte[] bytes(MultipartFile foto) {
        try {
            return foto == null ? null : foto.getBytes();
        } catch (IOException e) {
            throw BusinessException.badRequest("No se pudo leer la foto.");
        }
    }

    private static String mensaje(ChecadaResultadoDto r) {
        boolean entrada = r.tipo().name().equals("ENTRADA");
        return r.duplicada()
                ? "Tu " + (entrada ? "entrada" : "salida") + " ya estaba registrada a las " + r.horaLocal() + "."
                : (entrada ? "Entrada" : "Salida") + " registrada a las " + r.horaLocal() + ".";
    }

    /** Guardar el rechazo nunca debe cambiar la respuesta que recibe la tablet. */
    private static void guardarRechazo(Runnable accion) {
        try {
            accion.run();
        } catch (RuntimeException ignorado) {
            // ChecadaRechazadaService ya dejó el detalle en el log.
        }
    }

    /**
     * Mismo criterio que la tablet: 401 y 5xx se reintentan (se quedan en su cola);
     * cualquier otro 4xx es una regla de negocio y la tablet la descarta, así que se guarda para RH.
     */
    private static boolean seDescarta(BusinessException ex) {
        int s = ex.getStatus().value();
        return s >= 400 && s < 500 && s != 401;
    }
}
