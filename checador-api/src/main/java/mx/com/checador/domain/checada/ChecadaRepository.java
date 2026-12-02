package mx.com.checador.domain.checada;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChecadaRepository extends JpaRepository<Checada, Long> {

    @Query(value = "SELECT * FROM checada WHERE offline_uuid = :uuid", nativeQuery = true)
    Optional<Checada> porOfflineUuid(@Param("uuid") UUID uuid);

    /** Última checada válida del empleado hasta un momento (excluye las anuladas por corrección aprobada). */
    @Query(value = """
            SELECT c.*
            FROM checada c
            WHERE c.empleado_id = :empleadoId
              AND c.ts_checada <= :hasta
              AND NOT EXISTS (SELECT 1 FROM checada_correccion cc
                              WHERE cc.checada_id = c.checada_id AND cc.tipo = 'ANULACION' AND cc.estado = 'APROBADA')
            ORDER BY c.ts_checada DESC, c.folio_num DESC
            LIMIT 1
            """, nativeQuery = true)
    Optional<Checada> ultimaValida(@Param("empleadoId") Long empleadoId, @Param("hasta") Instant hasta);

    /** Checadas en un rango; empleadoId = 0 = todos. */
    @Query(value = """
            SELECT *
            FROM checada
            WHERE ts_checada >= :desde AND ts_checada < :hasta
              AND (:empleadoId = 0 OR empleado_id = :empleadoId)
            ORDER BY ts_checada DESC, folio_num DESC
            """, nativeQuery = true)
    List<Checada> enRango(@Param("desde") Instant desde, @Param("hasta") Instant hasta, @Param("empleadoId") long empleadoId);

    /** Pendientes de revisión (marcadas y sin decisión de RH), las más recientes primero. */
    @Query(value = """
            SELECT c.*
            FROM checada c
            WHERE c.requiere_revision
              AND NOT EXISTS (SELECT 1 FROM checada_revision r WHERE r.checada_id = c.checada_id)
            ORDER BY c.ts_checada DESC
            """, nativeQuery = true)
    List<Checada> porRevisar();

    /**
     * Checadas que cuentan para la jornada de un empleado en un rango, de la más antigua a la más reciente.
     * Excluye las anuladas por corrección aprobada y las que RH rechazó en revisión.
     */
    @Query(value = """
            SELECT c.*
            FROM checada c
            WHERE c.empleado_id = :empleadoId
              AND c.ts_checada >= :desde AND c.ts_checada < :hasta
              AND NOT EXISTS (SELECT 1 FROM checada_correccion cc
                              WHERE cc.checada_id = c.checada_id AND cc.tipo = 'ANULACION' AND cc.estado = 'APROBADA')
              AND NOT EXISTS (SELECT 1 FROM checada_revision r
                              WHERE r.checada_id = c.checada_id AND r.estado = 'RECHAZADA')
            ORDER BY c.ts_checada, c.folio_num
            """, nativeQuery = true)
    List<Checada> validasEnRango(@Param("empleadoId") Long empleadoId, @Param("desde") Instant desde,
                                 @Param("hasta") Instant hasta);

    /** Checadas generadas por correcciones de alta. */
    @Query(value = "SELECT * FROM checada WHERE correccion_id IN (:ids)", nativeQuery = true)
    List<Checada> deCorrecciones(@Param("ids") Collection<Long> ids);
}
