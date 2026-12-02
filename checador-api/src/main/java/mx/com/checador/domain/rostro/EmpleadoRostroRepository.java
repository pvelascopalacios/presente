package mx.com.checador.domain.rostro;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface EmpleadoRostroRepository extends JpaRepository<EmpleadoRostro, Long> {

    @Query(value = "SELECT * FROM empleado_rostro WHERE empleado_id = :empleadoId ORDER BY creado_en", nativeQuery = true)
    List<EmpleadoRostro> deEmpleado(@Param("empleadoId") Long empleadoId);

    /** Plantillas de los empleados activos de una sucursal que checan con rostro. */
    @Query(value = """
            SELECT r.*
            FROM empleado_rostro r
            JOIN empleado e ON e.empleado_id = r.empleado_id
            WHERE e.sucursal_id = :sucursalId
              AND e.activo
              AND e.metodo_checada = 'FACIAL'
              AND r.modelo = :modelo
            ORDER BY r.empleado_id, r.creado_en
            """, nativeQuery = true)
    List<EmpleadoRostro> deSucursal(@Param("sucursalId") Long sucursalId, @Param("modelo") String modelo);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "DELETE FROM empleado_rostro WHERE empleado_id = :empleadoId", nativeQuery = true)
    int borrarDeEmpleado(@Param("empleadoId") Long empleadoId);
}
