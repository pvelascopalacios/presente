package mx.com.checador.domain.jornada;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface AlertaRepository extends JpaRepository<Alerta, Long> {

    @Query(value = """
            SELECT *
            FROM alerta
            WHERE empleado_id = :empleadoId AND tipo = :tipo AND fecha_referencia = :fecha
            """, nativeQuery = true)
    Optional<Alerta> buscar(@Param("empleadoId") Long empleadoId, @Param("tipo") String tipo, @Param("fecha") LocalDate fecha);

    /** Alertas de un empleado con fecha de referencia en el rango (para reevaluarlas). */
    @Query(value = """
            SELECT *
            FROM alerta
            WHERE empleado_id = :empleadoId AND fecha_referencia BETWEEN :desde AND :hasta
            """, nativeQuery = true)
    List<Alerta> deEmpleadoEnRango(@Param("empleadoId") Long empleadoId, @Param("desde") LocalDate desde,
                                   @Param("hasta") LocalDate hasta);

    /** Lista para el panel; estado vacío = todas. Las abiertas y más recientes primero. */
    @Query(value = """
            SELECT *
            FROM alerta
            WHERE (:estado = '' OR estado = :estado)
              AND fecha_referencia BETWEEN :desde AND :hasta
            ORDER BY (estado = 'ABIERTA') DESC, fecha_referencia DESC, alerta_id DESC
            """, nativeQuery = true)
    List<Alerta> listar(@Param("estado") String estado, @Param("desde") LocalDate desde, @Param("hasta") LocalDate hasta);

    @Query(value = "SELECT count(*) FROM alerta WHERE estado = 'ABIERTA'", nativeQuery = true)
    long abiertas();
}
