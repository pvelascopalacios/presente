package mx.com.checador.kiosco.dto;

import java.time.Instant;
import java.util.List;

/** Todas las plantillas de la sucursal de la tablet. La tablet reemplaza su copia completa. */
public record PlantillasDto(String modelo, int dimension, Instant generadoEn, List<Empleado> empleados) {

    public record Empleado(Long empleadoId, String numeroEmpleado, String nombre, List<String> embeddings) {
    }
}
