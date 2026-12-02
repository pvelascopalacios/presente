package mx.com.checador.common;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;

public final class ApiResponses {

    private ApiResponses() {
    }

    public static <T> ResponseEntity<ApiResponse<T>> ok(T data) {
        return ResponseEntity.ok(new ApiResponse<>(true, List.of(), data, null));
    }

    public static <T> ResponseEntity<ApiResponse<T>> ok(List<String> messages, T data) {
        return ResponseEntity.ok(new ApiResponse<>(true, messages, data, null));
    }

    public static ResponseEntity<ApiResponse<Void>> ok(List<String> messages) {
        return ResponseEntity.ok(new ApiResponse<>(true, messages, null, null));
    }

    public static <T> ResponseEntity<ApiResponse<T>> created(List<String> messages, T data) {
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse<>(true, messages, data, null));
    }

    public static ResponseEntity<ApiResponse<Void>> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(new ApiResponse<>(false, List.of(message), null, null));
    }

    public static ResponseEntity<ApiResponse<Void>> error(HttpStatus status, String message, Map<String, String> errors) {
        return ResponseEntity.status(status).body(new ApiResponse<>(false, List.of(message), null, errors));
    }
}
