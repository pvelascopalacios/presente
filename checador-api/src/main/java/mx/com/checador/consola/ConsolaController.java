package mx.com.checador.consola;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import mx.com.checador.consola.ConsolaPermisos.Permiso;
import mx.com.checador.consola.dto.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Consola de administración. Todo /api/consola/** exige un usuario de la consola (SecurityConfig), salvo el
 * login; además, cada acción revisa el rol del usuario contra la base (ConsolaPermisos) y queda en la
 * actividad de la consola.
 */
@RestController
@RequestMapping("/api/consola")
@RequiredArgsConstructor
public class ConsolaController {

    private final ConsolaAuthService auth;
    private final ConsolaService consola;
    private final PlanesProperties planes;
    private final ConsolaProperties props;
    private final ConsolaContadorService contadores;
    private final ConsolaEquipoService equipo;
    private final ConsolaActividadService actividad;
    private final ConsolaPermisos permisos;

    // ---- Sesión ----

    @PostMapping("/auth/login")
    public ResponseEntity<ApiResponse<ConsolaSesionDto>> entrar(@Valid @RequestBody ConsolaLoginRequest req) {
        return ApiResponses.ok(auth.entrar(req.correo(), req.password()));
    }

    @GetMapping("/auth/yo")
    public ResponseEntity<ApiResponse<AdminConsolaDto>> yo(@AuthenticationPrincipal Jwt jwt) {
        return ApiResponses.ok(auth.yo(adminId(jwt)));
    }

    @PostMapping("/auth/password")
    public ResponseEntity<ApiResponse<ConsolaSesionDto>> cambiarPassword(@AuthenticationPrincipal Jwt jwt,
                                                                         @Valid @RequestBody ConsolaPasswordRequest req) {
        return ApiResponses.ok(List.of("Contraseña actualizada."), auth.cambiarPassword(adminId(jwt), req.actual(), req.nueva()));
    }

    @GetMapping("/configuracion")
    public ResponseEntity<ApiResponse<ConfiguracionConsolaDto>> configuracion(@AuthenticationPrincipal Jwt jwt) {
        permisos.requiere(jwt, Permiso.VER);
        return ApiResponses.ok(new ConfiguracionConsolaDto(planes, props.dominioBase()));
    }

    // ---- Empresas ----

    @GetMapping("/empresas")
    public ResponseEntity<ApiResponse<List<EmpresaConsolaDto>>> listar(@AuthenticationPrincipal Jwt jwt) {
        permisos.requiere(jwt, Permiso.VER);
        return ApiResponses.ok(consola.listar());
    }

    @GetMapping("/cobrado")
    public ResponseEntity<ApiResponse<List<CobradoMesDto>>> cobrado(@AuthenticationPrincipal Jwt jwt) {
        permisos.requiere(jwt, Permiso.VER);
        return ApiResponses.ok(consola.cobradoPorMes(6));
    }

    @GetMapping("/empresas/clave-disponible")
    public ResponseEntity<ApiResponse<Map<String, Boolean>>> claveDisponible(@AuthenticationPrincipal Jwt jwt,
                                                                             @RequestParam String clave) {
        permisos.requiere(jwt, Permiso.ALTA);
        return ApiResponses.ok(Map.of("disponible", consola.claveDisponible(clave)));
    }

    @GetMapping("/empresas/{id}")
    public ResponseEntity<ApiResponse<EmpresaDetalleDto>> detalle(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        permisos.requiere(jwt, Permiso.VER);
        return ApiResponses.ok(consola.detalle(id));
    }

    @PostMapping("/empresas")
    public ResponseEntity<ApiResponse<EmpresaCreadaDto>> crear(@AuthenticationPrincipal Jwt jwt,
                                                               @Valid @RequestBody NuevaEmpresaRequest req) {
        Long admin = permisos.requiere(jwt, Permiso.ALTA);
        EmpresaCreadaDto r = consola.crear(req, admin);
        actividad.registrar(admin, "EMPRESA_ALTA", r.empresa().empresaId(), "Plan " + req.plan());
        return ApiResponses.created(List.of("Empresa creada."), r);
    }

    @PutMapping("/empresas/{id}/suscripcion")
    public ResponseEntity<ApiResponse<EmpresaDetalleDto>> suscripcion(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
                                                                      @Valid @RequestBody SuscripcionRequest req) {
        Long admin = permisos.requiere(jwt, Permiso.COBRANZA);
        ConResultado<EmpresaDetalleDto> r = consola.cambiarSuscripcion(id, req, admin);
        actividad.registrar(admin, "PLAN_CAMBIO", id, "Plan " + req.plan() + " · próximo cobro " + req.proximoCobro());
        return ApiResponses.ok(r.mensajes(), r.data());
    }

    @PutMapping("/empresas/{id}/equipos/{dispositivoId}/propiedad")
    public ResponseEntity<ApiResponse<EmpresaDetalleDto>> propiedad(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
                                                                    @PathVariable Long dispositivoId,
                                                                    @Valid @RequestBody PropiedadRequest req) {
        Long admin = permisos.requiere(jwt, Permiso.COBRANZA);
        ConResultado<EmpresaDetalleDto> r = consola.cambiarPropiedad(id, dispositivoId, req.propiedad(), admin);
        String codigo = r.data().equipos().stream().filter(q -> q.dispositivoId().equals(dispositivoId))
                .map(EquipoConsolaDto::codigo).findFirst().orElse("#" + dispositivoId);
        actividad.registrar(admin, "EQUIPO_PROPIEDAD", id,
                codigo + " → " + ("RENTA".equals(req.propiedad()) ? "rentado" : "propio"));
        return ApiResponses.ok(r.mensajes(), r.data());
    }

    @PostMapping("/empresas/{id}/equipos/confirmar")
    public ResponseEntity<ApiResponse<EmpresaDetalleDto>> confirmarEquipos(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        Long admin = permisos.requiere(jwt, Permiso.COBRANZA);
        ConResultado<EmpresaDetalleDto> r = consola.confirmarEquipos(id, admin);
        actividad.registrar(admin, "EQUIPOS_CONFIRMADOS", id, null);
        return ApiResponses.ok(r.mensajes(), r.data());
    }

    @PostMapping("/empresas/{id}/pagos")
    public ResponseEntity<ApiResponse<EmpresaDetalleDto>> pago(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
                                                               @Valid @RequestBody PagoRequest req) {
        Long admin = permisos.requiere(jwt, Permiso.COBRANZA);
        ConResultado<EmpresaDetalleDto> r = consola.registrarPago(id, req, admin);
        actividad.registrar(admin, "PAGO", id, req.concepto() + " · $" + req.monto().toPlainString());
        return ApiResponses.ok(r.mensajes(), r.data());
    }

    @PostMapping("/empresas/{id}/suspender")
    public ResponseEntity<ApiResponse<EmpresaDetalleDto>> suspender(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        Long admin = permisos.requiere(jwt, Permiso.COBRANZA);
        EmpresaDetalleDto d = consola.suspender(id, admin);
        actividad.registrar(admin, "EMPRESA_SUSPENDIDA", id, null);
        return ApiResponses.ok(List.of("Empresa suspendida. Sus tablets siguen guardando checadas."), d);
    }

    @PostMapping("/empresas/{id}/reactivar")
    public ResponseEntity<ApiResponse<EmpresaDetalleDto>> reactivar(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        Long admin = permisos.requiere(jwt, Permiso.COBRANZA);
        ConResultado<EmpresaDetalleDto> r = consola.reactivar(id, admin);
        actividad.registrar(admin, "EMPRESA_REACTIVADA", id, null);
        return ApiResponses.ok(r.mensajes(), r.data());
    }

    @PostMapping("/empresas/{id}/restablecer-rh")
    public ResponseEntity<ApiResponse<AccesoRhDto>> restablecerRh(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        Long admin = permisos.requiere(jwt, Permiso.SOPORTE);
        AccesoRhDto r = consola.restablecerAccesoRh(id, admin);
        actividad.registrar(admin, "ACCESO_RH_RESTABLECIDO", id, null);
        return ApiResponses.ok(List.of("Contraseña temporal generada."), r);
    }

    @PostMapping("/empresas/{id}/titular")
    public ResponseEntity<ApiResponse<EmpresaDetalleDto>> reasignarTitular(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
                                                                           @Valid @RequestBody ReasignarTitularRequest req) {
        Long admin = permisos.requiere(jwt, Permiso.SOPORTE);
        EmpresaDetalleDto d = consola.reasignarTitular(id, req.usuarioId(), req.motivo(), admin);
        actividad.registrar(admin, "TITULAR_REASIGNADO", id, d.titular().correo() + " · " + req.motivo().trim());
        return ApiResponses.ok(List.of("Titular reasignado."), d);
    }

    // ---- Contadores externos ----

    @GetMapping("/contadores")
    public ResponseEntity<ApiResponse<List<ContadorConsolaDto>>> contadores(@AuthenticationPrincipal Jwt jwt) {
        permisos.requiere(jwt, Permiso.SOPORTE);
        return ApiResponses.ok(contadores.listar());
    }

    @GetMapping("/contadores/empresas")
    public ResponseEntity<ApiResponse<List<EmpresaNombreDto>>> empresasParaContador(@AuthenticationPrincipal Jwt jwt) {
        permisos.requiere(jwt, Permiso.SOPORTE);
        return ApiResponses.ok(contadores.empresas());
    }

    @PostMapping("/contadores")
    public ResponseEntity<ApiResponse<AccesoContadorDto>> crearContador(@AuthenticationPrincipal Jwt jwt,
                                                                        @Valid @RequestBody ContadorRequest req) {
        Long admin = permisos.requiere(jwt, Permiso.SOPORTE);
        AccesoContadorDto r = contadores.crear(req, admin);
        actividad.registrar(admin, "CONTADOR_ALTA", null, req.nombre());
        return ApiResponses.created(List.of("Contador dado de alta."), r);
    }

    @PutMapping("/contadores/{id}")
    public ResponseEntity<ApiResponse<ContadorConsolaDto>> actualizarContador(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
                                                                              @Valid @RequestBody ContadorRequest req) {
        Long admin = permisos.requiere(jwt, Permiso.SOPORTE);
        ContadorConsolaDto r = contadores.actualizar(id, req, admin);
        actividad.registrar(admin, "CONTADOR_CAMBIO", null, req.nombre());
        return ApiResponses.ok(List.of("Contador actualizado."), r);
    }

    @PostMapping("/contadores/{id}/restablecer")
    public ResponseEntity<ApiResponse<AccesoContadorDto>> restablecerContador(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        Long admin = permisos.requiere(jwt, Permiso.SOPORTE);
        AccesoContadorDto r = contadores.restablecer(id, admin);
        actividad.registrar(admin, "CONTADOR_CONTRASENA", null, r.correo());
        return ApiResponses.ok(List.of("Contraseña temporal generada."), r);
    }

    // ---- Equipo de la consola (solo Dueño) ----

    @GetMapping("/equipo")
    public ResponseEntity<ApiResponse<List<MiembroConsolaDto>>> equipo(@AuthenticationPrincipal Jwt jwt) {
        permisos.requiere(jwt, Permiso.EQUIPO);
        return ApiResponses.ok(equipo.listar());
    }

    @PostMapping("/equipo")
    public ResponseEntity<ApiResponse<AccesoMiembroDto>> crearMiembro(@AuthenticationPrincipal Jwt jwt,
                                                                      @Valid @RequestBody MiembroRequest req) {
        Long admin = permisos.requiere(jwt, Permiso.EQUIPO);
        AccesoMiembroDto r = equipo.crear(req, admin);
        actividad.registrar(admin, "USUARIO_CONSOLA_ALTA", null, req.nombre() + " · " + req.rol());
        return ApiResponses.created(List.of("Usuario de la consola creado."), r);
    }

    @PutMapping("/equipo/{id}")
    public ResponseEntity<ApiResponse<MiembroConsolaDto>> actualizarMiembro(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
                                                                            @Valid @RequestBody MiembroRequest req) {
        Long admin = permisos.requiere(jwt, Permiso.EQUIPO);
        MiembroConsolaDto r = equipo.actualizar(id, req, admin);
        actividad.registrar(admin, "USUARIO_CONSOLA_CAMBIO", null,
                r.nombre() + " · " + r.rol() + (r.activo() ? "" : " · desactivado"));
        return ApiResponses.ok(List.of("Usuario actualizado."), r);
    }

    @PostMapping("/equipo/{id}/restablecer")
    public ResponseEntity<ApiResponse<AccesoMiembroDto>> restablecerMiembro(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        Long admin = permisos.requiere(jwt, Permiso.EQUIPO);
        AccesoMiembroDto r = equipo.restablecer(id);
        actividad.registrar(admin, "USUARIO_CONSOLA_CONTRASENA", null, r.miembro().nombre());
        return ApiResponses.ok(List.of("Contraseña temporal generada."), r);
    }

    @GetMapping("/actividad")
    public ResponseEntity<ApiResponse<List<ActividadConsolaDto>>> actividad(@AuthenticationPrincipal Jwt jwt) {
        permisos.requiere(jwt, Permiso.EQUIPO);
        return ApiResponses.ok(actividad.recientes(200));
    }

    private static Long adminId(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }
}
