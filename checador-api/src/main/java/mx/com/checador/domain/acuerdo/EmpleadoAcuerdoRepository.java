package mx.com.checador.domain.acuerdo;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface EmpleadoAcuerdoRepository extends JpaRepository<EmpleadoAcuerdo, Long> {

    @Query(value = """
            SELECT *
            FROM empleado_acuerdo
            WHERE empleado_id = :empleadoId AND acuerdo_version_id = :versionId
            """, nativeQuery = true)
    Optional<EmpleadoAcuerdo> firma(@Param("empleadoId") Long empleadoId, @Param("versionId") Long versionId);

    @Query(value = "SELECT * FROM empleado_acuerdo WHERE acuerdo_version_id = :versionId", nativeQuery = true)
    List<EmpleadoAcuerdo> deVersion(@Param("versionId") Long versionId);

    @Query(value = """
            SELECT count(*) > 0
            FROM empleado_acuerdo
            WHERE empleado_id = :empleadoId AND consentimiento_biometrico
            """, nativeQuery = true)
    boolean conConsentimientoBiometrico(@Param("empleadoId") Long empleadoId);

    @Query(value = "SELECT * FROM empleado_acuerdo WHERE empleado_id = :empleadoId ORDER BY firmado_en", nativeQuery = true)
    List<EmpleadoAcuerdo> deEmpleado(@Param("empleadoId") Long empleadoId);
}
