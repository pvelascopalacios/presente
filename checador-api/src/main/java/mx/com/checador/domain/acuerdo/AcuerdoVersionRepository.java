package mx.com.checador.domain.acuerdo;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface AcuerdoVersionRepository extends JpaRepository<AcuerdoVersion, Long> {

    @Query(value = "SELECT * FROM acuerdo_version ORDER BY vigente_desde DESC, acuerdo_version_id DESC", nativeQuery = true)
    List<AcuerdoVersion> listar();

    /** La versión que rige en una fecha: la más reciente con vigente_desde <= fecha. */
    @Query(value = """
            SELECT *
            FROM acuerdo_version
            WHERE vigente_desde <= :fecha
            ORDER BY vigente_desde DESC, acuerdo_version_id DESC
            LIMIT 1
            """, nativeQuery = true)
    Optional<AcuerdoVersion> vigente(@Param("fecha") LocalDate fecha);
}
