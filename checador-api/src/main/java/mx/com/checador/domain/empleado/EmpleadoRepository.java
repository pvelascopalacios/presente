package mx.com.checador.domain.empleado;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface EmpleadoRepository extends JpaRepository<Empleado, Long> {

    /**
     * q = '' sin filtro (o número exacto / parte del nombre); sucursalId = 0 sin filtro.
     * Se usan centinelas en lugar de null para no depender de cómo se tipan los null en consultas nativas.
     */
    @Query(value = """
            SELECT *
            FROM empleado
            WHERE (:sucursalId = 0 OR sucursal_id = :sucursalId)
              AND (:q = ''
                   OR numero_empleado = :q
                   OR (nombre || ' ' || apellido_paterno || ' ' || coalesce(apellido_materno, '')) ILIKE '%' || :q || '%')
            ORDER BY activo DESC, apellido_paterno, apellido_materno, nombre
            """, nativeQuery = true)
    List<Empleado> buscar(@Param("q") String q, @Param("sucursalId") long sucursalId);

    /** Activos (opcionalmente de una sucursal: 0 = todas), por apellido. */
    @Query(value = """
            SELECT *
            FROM empleado
            WHERE activo AND (:sucursalId = 0 OR sucursal_id = :sucursalId)
            ORDER BY apellido_paterno, apellido_materno, nombre
            """, nativeQuery = true)
    List<Empleado> activos(@Param("sucursalId") long sucursalId);

    @Query(value = "SELECT * FROM empleado WHERE numero_empleado = :numero", nativeQuery = true)
    Optional<Empleado> porNumero(@Param("numero") String numero);
}
