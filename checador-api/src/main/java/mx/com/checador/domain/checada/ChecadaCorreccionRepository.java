package mx.com.checador.domain.checada;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface ChecadaCorreccionRepository extends JpaRepository<ChecadaCorreccion, Long> {

    /** estado = '' = todas. */
    @Query(value = """
            SELECT *
            FROM checada_correccion
            WHERE (:estado = '' OR estado = :estado)
            ORDER BY creado_en DESC
            """, nativeQuery = true)
    List<ChecadaCorreccion> listar(@Param("estado") String estado);

    /** Las que pidió un usuario (jefe de área), las más recientes primero. */
    @Query(value = """
            SELECT *
            FROM checada_correccion
            WHERE solicitado_por = :usuarioId AND (:estado = '' OR estado = :estado)
            ORDER BY creado_en DESC
            LIMIT 100
            """, nativeQuery = true)
    List<ChecadaCorreccion> deUsuario(@Param("usuarioId") Long usuarioId, @Param("estado") String estado);

    /** ¿Ya hay un cambio de hora pendiente o aprobado para esa checada? */
    @Query(value = """
            SELECT count(*) > 0
            FROM checada_correccion
            WHERE reemplaza_checada_id = :checadaId AND estado IN ('SOLICITADA', 'APROBADA')
            """, nativeQuery = true)
    boolean reemplazoActivo(@Param("checadaId") Long checadaId);

    /** Checadas de la lista con anulación aprobada. */
    @Query(value = """
            SELECT checada_id
            FROM checada_correccion
            WHERE tipo = 'ANULACION' AND estado = 'APROBADA' AND checada_id IN (:ids)
            """, nativeQuery = true)
    List<Long> anuladasEntre(@Param("ids") Collection<Long> ids);

    @Query(value = """
            SELECT count(*) > 0
            FROM checada_correccion
            WHERE tipo = 'ANULACION' AND checada_id = :checadaId AND estado IN ('SOLICITADA', 'APROBADA')
            """, nativeQuery = true)
    boolean anulacionActiva(@Param("checadaId") Long checadaId);
}
