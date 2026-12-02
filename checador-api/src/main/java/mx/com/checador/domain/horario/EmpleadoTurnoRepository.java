package mx.com.checador.domain.horario;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface EmpleadoTurnoRepository extends JpaRepository<EmpleadoTurno, Long> {

    @Query(value = "SELECT * FROM empleado_turno WHERE empleado_id = :empleadoId ORDER BY vigente_desde DESC", nativeQuery = true)
    List<EmpleadoTurno> historial(@Param("empleadoId") Long empleadoId);

    @Query(value = "SELECT * FROM empleado_turno WHERE empleado_id = :empleadoId AND vigente_hasta IS NULL", nativeQuery = true)
    Optional<EmpleadoTurno> abierta(@Param("empleadoId") Long empleadoId);

    /** Asignación que rige en una fecha. */
    @Query(value = """
            SELECT *
            FROM empleado_turno
            WHERE empleado_id = :empleadoId
              AND vigente_desde <= :fecha
              AND (vigente_hasta IS NULL OR vigente_hasta >= :fecha)
            LIMIT 1
            """, nativeQuery = true)
    Optional<EmpleadoTurno> vigenteEn(@Param("empleadoId") Long empleadoId, @Param("fecha") LocalDate fecha);
}
