package mx.com.checador.common;

import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> negocio(BusinessException ex) {
        return ApiResponses.error(ex.getStatus(), ex.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> validacion(MethodArgumentNotValidException ex) {
        Map<String, String> errores = new LinkedHashMap<>();
        for (FieldError fe : ex.getBindingResult().getFieldErrors()) {
            errores.putIfAbsent(fe.getField(), fe.getDefaultMessage());
        }
        return ApiResponses.error(HttpStatus.BAD_REQUEST, "Revisa los campos marcados.", errores);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> cuerpoInvalido(HttpMessageNotReadableException ex) {
        return ApiResponses.error(HttpStatus.BAD_REQUEST,
                "El cuerpo de la petición no tiene un formato válido (revisa fechas AAAA-MM-DD y horas HH:mm).");
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<Void>> parametroInvalido(MethodArgumentTypeMismatchException ex) {
        return ApiResponses.error(HttpStatus.BAD_REQUEST, "El parámetro '" + ex.getName() + "' no es válido.");
    }

    @ExceptionHandler({HandlerMethodValidationException.class, ConstraintViolationException.class})
    public ResponseEntity<ApiResponse<Void>> parametroFueraDeRango(Exception ex) {
        return ApiResponses.error(HttpStatus.BAD_REQUEST, "Algún parámetro de la petición no es válido.");
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiResponse<Void>> parametroFaltante(MissingServletRequestParameterException ex) {
        return ApiResponses.error(HttpStatus.BAD_REQUEST, "Falta el parámetro '" + ex.getParameterName() + "'.");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Void>> integridad(DataIntegrityViolationException ex) {
        return ConstraintMessages.buscar(ex)
                .map(m -> ApiResponses.error(HttpStatus.CONFLICT, m))
                .orElseGet(() -> {
                    log.warn("Violación de integridad no traducida", ex);
                    return ApiResponses.error(HttpStatus.CONFLICT, "Los datos chocan con un registro existente.");
                });
    }

    @ExceptionHandler({AccessDeniedException.class, AuthorizationDeniedException.class})
    public ResponseEntity<ApiResponse<Void>> sinPermiso(RuntimeException ex) {
        return ApiResponses.error(HttpStatus.FORBIDDEN, "No tienes permiso para esta acción.");
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> rutaInexistente(NoResourceFoundException ex) {
        return ApiResponses.error(HttpStatus.NOT_FOUND, "La ruta no existe.");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> inesperado(Exception ex) {
        // Algunas violaciones (p. ej. EXCLUDE) llegan envueltas en otra excepción.
        return ConstraintMessages.buscar(ex)
                .map(m -> ApiResponses.error(HttpStatus.CONFLICT, m))
                .orElseGet(() -> {
                    log.error("Error no controlado", ex);
                    return ApiResponses.error(HttpStatus.INTERNAL_SERVER_ERROR, "Ocurrió un error inesperado.");
                });
    }
}
