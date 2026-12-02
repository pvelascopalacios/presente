package mx.com.checador.domain.lft;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Optional;

public interface LftParametroRepository extends JpaRepository<LftParametro, Long> {

    /** Parámetros vigentes en una fecha: la fila más reciente con vigente_desde <= fecha. */
    @Query(value = """
            SELECT *
            FROM lft_parametro
            WHERE vigente_desde <= :fecha
            ORDER BY vigente_desde DESC
            LIMIT 1
            """, nativeQuery = true)
    Optional<LftParametro> findVigente(@Param("fecha") LocalDate fecha);

    /** El siguiente cambio de límites después de una fecha (p. ej. el de 2027). */
    @Query(value = """
            SELECT *
            FROM lft_parametro
            WHERE vigente_desde > :fecha
            ORDER BY vigente_desde
            LIMIT 1
            """, nativeQuery = true)
    Optional<LftParametro> findSiguiente(@Param("fecha") LocalDate fecha);
}
