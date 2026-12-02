package mx.com.checador.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mx.com.checador.auth.dto.LoginRequest;
import mx.com.checador.usuario.dto.CambiarPasswordRequest;
import mx.com.checador.auth.dto.RefreshRequest;
import mx.com.checador.auth.dto.SesionDto;
import mx.com.checador.common.ApiResponse;
import mx.com.checador.common.ApiResponses;
import mx.com.checador.security.CurrentUser;
import mx.com.checador.security.CurrentUserService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.InetAddress;
import java.util.List;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final CurrentUserService currentUser;

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<SesionDto>> login(@Valid @RequestBody LoginRequest req, HttpServletRequest http) {
        return ApiResponses.ok(authService.login(req.correo(), req.password(), req.clave(), ip(http), http.getHeader("User-Agent")));
    }

    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<SesionDto>> refresh(@Valid @RequestBody RefreshRequest req, HttpServletRequest http) {
        return ApiResponses.ok(authService.refrescar(req.refreshToken(), ip(http), http.getHeader("User-Agent")));
    }

    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<Void>> logout(@Valid @RequestBody RefreshRequest req) {
        authService.cerrarSesion(req.refreshToken());
        return ApiResponses.ok(List.of("Sesión cerrada."));
    }

    /** Cambia la contraseña propia (también la temporal). Devuelve una sesión nueva: las anteriores se cierran. */
    @PostMapping("/password")
    public ResponseEntity<ApiResponse<SesionDto>> cambiarPassword(@Valid @RequestBody CambiarPasswordRequest req,
                                                                  HttpServletRequest http) {
        SesionDto s = authService.cambiarPassword(currentUser.requerido().usuarioId(), req.actual(), req.nueva(),
                ip(http), http.getHeader("User-Agent"));
        return ApiResponses.ok(List.of("Contraseña actualizada."), s);
    }

    /** Datos del usuario del token actual. */
    @GetMapping("/yo")
    public ResponseEntity<ApiResponse<CurrentUser>> yo() {
        return ApiResponses.ok(currentUser.requerido());
    }

    private static InetAddress ip(HttpServletRequest http) {
        try {
            return InetAddress.getByName(http.getRemoteAddr());
        } catch (Exception e) {
            return null;
        }
    }
}
