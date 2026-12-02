package mx.com.checador.domain.jornada;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface JornadaDiaRepository extends JpaRepository<JornadaDia, Long> {

    @Query(value = "SELECT * FROM jornada_dia WHERE empleado_id = :empleadoId AND fecha = :fecha", nativeQuery = true)
    Optional<JornadaDia> porEmpleadoYFecha(@Param("empleadoId") Long empleadoId, @Param("fecha") LocalDate fecha);

    /** Jornadas en un rango de fechas (inclusive); empleadoId = 0 = todos. */
    @Query(value = """
            SELECT *
            FROM jornada_dia
            WHERE fecha BETWEEN :desde AND :hasta
              AND (:empleadoId = 0 OR empleado_id = :empleadoId)
            ORDER BY fecha, empleado_id
            """, nativeQuery = true)
    List<JornadaDia> enRango(@Param("desde") LocalDate desde, @Param("hasta") LocalDate hasta,
                             @Param("empleadoId") long empleadoId);
}
