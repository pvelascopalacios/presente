package mx.com.checador.domain.rostro;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface EnrolamientoCodigoRepository extends JpaRepository<EnrolamientoCodigo, Long> {

    @Query(value = """
            SELECT *
            FROM enrolamiento_codigo
            WHERE codigo_hash = :hash AND usado_en IS NULL AND expira_en > :ahora
            """, nativeQuery = true)
    Optional<EnrolamientoCodigo> vigente(@Param("hash") String hash, @Param("ahora") Instant ahora);

    /** Al generar uno nuevo, los anteriores sin usar del mismo empleado dejan de servir. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE enrolamiento_codigo
            SET expira_en = :ahora
            WHERE empleado_id = :empleadoId AND usado_en IS NULL AND expira_en > :ahora
            """, nativeQuery = true)
    int invalidarAnteriores(@Param("empleadoId") Long empleadoId, @Param("ahora") Instant ahora);
}
