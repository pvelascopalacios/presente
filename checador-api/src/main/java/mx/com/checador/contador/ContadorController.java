package mx.com.checador.contador;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.auth.dto.SesionDto;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import mx.com.checador.contador.dto.ContadorDto;
import mx.com.checador.contador.dto.ContadorEmpresaDto;
import mx.com.checador.contador.dto.ContadorLoginRequest;
import mx.com.checador.contador.dto.ContadorPasswordRequest;
import mx.com.checador.contador.dto.ContadorSesionDto;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

/**
 * Contadores externos. Todo /api/contador/** exige el token del contador (SecurityConfig), salvo el login.
 * Dentro de una empresa el contador usa el panel normal con rol CONTADOR.
 */
@RestController
@RequestMapping("/api/contador")
@RequiredArgsConstructor
public class ContadorController {

    private final ContadorAuthService auth;
    private final ContadorService contador;

    @PostMapping("/auth/login")
    public ResponseEntity<ApiResponse<ContadorSesionDto>> entrar(@Valid @RequestBody ContadorLoginRequest req) {
        return ApiResponses.ok(auth.entrar(req.correo(), req.password()));
    }

    @GetMapping("/auth/yo")
    public ResponseEntity<ApiResponse<ContadorDto>> yo(@AuthenticationPrincipal Jwt jwt) {
        return ApiResponses.ok(auth.yo(id(jwt)));
    }

    @PostMapping("/auth/password")
    public ResponseEntity<ApiResponse<ContadorSesionDto>> cambiarPassword(@AuthenticationPrincipal Jwt jwt,
                                                                          @Valid @RequestBody ContadorPasswordRequest req) {
        return ApiResponses.ok(List.of("Contraseña actualizada."), auth.cambiarPassword(id(jwt), req.actual(), req.nueva()));
    }

    @GetMapping("/empresas")
    public ResponseEntity<ApiResponse<List<ContadorEmpresaDto>>> empresas(@AuthenticationPrincipal Jwt jwt) {
        return ApiResponses.ok(contador.empresas(id(jwt)));
    }

    /** Devuelve una sesión del panel dentro de esa empresa. */
    @PostMapping("/empresas/{empresaId}/entrar")
    public ResponseEntity<ApiResponse<SesionDto>> entrarEmpresa(@AuthenticationPrincipal Jwt jwt, @PathVariable Long empresaId,
                                                                HttpServletRequest request) {
        return ApiResponses.ok(contador.entrarEmpresa(id(jwt), empresaId, ip(request), request.getHeader("User-Agent")));
    }

    /** .zip con una carpeta por empresa. tipos: checadas, asistencia, concentrado, horas-extra. empresas vacío = todas. */
    @GetMapping("/exportar")
    public ResponseEntity<byte[]> exportar(@AuthenticationPrincipal Jwt jwt,
                                           @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                                           @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
                                           @RequestParam List<String> tipos,
                                           @RequestParam(required = false) List<Long> empresas) {
        byte[] zip = contador.exportar(id(jwt), desde, hasta, tipos, empresas);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("checadas_" + desde + "_" + hasta + ".zip", StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType("application/zip"))
                .contentLength(zip.length)
                .body(zip);
    }

    private static Long id(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }

    private static InetAddress ip(HttpServletRequest request) {
        try {
            return InetAddress.getByName(request.getRemoteAddr());
        } catch (UnknownHostException e) {
            return null;
        }
    }
}
