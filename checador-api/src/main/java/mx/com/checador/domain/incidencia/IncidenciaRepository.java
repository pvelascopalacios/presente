package mx.com.checador.domain.incidencia;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface IncidenciaRepository extends JpaRepository<Incidencia, Long> {

    /** Incidencia aprobada que cubre una fecha (a lo más una: no se pueden traslapar). */
    @Query(value = """
            SELECT *
            FROM incidencia
            WHERE empleado_id = :empleadoId AND estado = 'APROBADA'
              AND :fecha BETWEEN fecha_inicio AND fecha_fin
            LIMIT 1
            """, nativeQuery = true)
    Optional<Incidencia> aprobadaEn(@Param("empleadoId") Long empleadoId, @Param("fecha") LocalDate fecha);

    /** Vigentes (solicitadas o aprobadas) que se cruzan con un periodo, sin contar una (0 = ninguna). */
    @Query(value = """
            SELECT *
            FROM incidencia
            WHERE empleado_id = :empleadoId AND estado IN ('SOLICITADA', 'APROBADA')
              AND fecha_inicio <= :hasta AND fecha_fin >= :desde
              AND incidencia_id <> :excepto
            """, nativeQuery = true)
    List<Incidencia> vigentesQueSeCruzan(@Param("empleadoId") Long empleadoId, @Param("desde") LocalDate desde,
                                         @Param("hasta") LocalDate hasta, @Param("excepto") long excepto);

    /** Lista para el panel: las que se cruzan con el rango; estado vacío = todas; empleadoId 0 = todos. */
    @Query(value = """
            SELECT *
            FROM incidencia
            WHERE fecha_inicio <= :hasta AND fecha_fin >= :desde
              AND (:estado = '' OR estado = :estado)
              AND (:empleadoId = 0 OR empleado_id = :empleadoId)
            ORDER BY (estado = 'SOLICITADA') DESC, fecha_inicio DESC, incidencia_id DESC
            """, nativeQuery = true)
    List<Incidencia> listar(@Param("estado") String estado, @Param("desde") LocalDate desde,
                            @Param("hasta") LocalDate hasta, @Param("empleadoId") long empleadoId);

    /** Días de vacaciones por estado (para el saldo): SOLICITADA o APROBADA. */
    @Query(value = """
            SELECT coalesce(sum(i.dias_laborables), 0)
            FROM incidencia i
            JOIN tipo_incidencia t ON t.tipo_incidencia_id = i.tipo_incidencia_id
            WHERE i.empleado_id = :empleadoId AND t.descuenta_vacaciones AND i.estado = :estado
              AND i.incidencia_id <> :excepto
            """, nativeQuery = true)
    int diasDeVacaciones(@Param("empleadoId") Long empleadoId, @Param("estado") String estado,
                         @Param("excepto") long excepto);

    /** Incidencias de vacaciones de un empleado (detalle del saldo), las más recientes primero. */
    @Query(value = """
            SELECT i.*
            FROM incidencia i
            JOIN tipo_incidencia t ON t.tipo_incidencia_id = i.tipo_incidencia_id
            WHERE i.empleado_id = :empleadoId AND t.descuenta_vacaciones AND i.estado IN ('SOLICITADA', 'APROBADA')
            ORDER BY i.fecha_inicio DESC
            """, nativeQuery = true)
    List<Incidencia> vacacionesDe(@Param("empleadoId") Long empleadoId);
}
