package mx.com.checador.domain.incidencia;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface VacacionesAjusteRepository extends JpaRepository<VacacionesAjuste, Long> {

    @Query(value = "SELECT * FROM vacaciones_ajuste WHERE empleado_id = :empleadoId ORDER BY creado_en DESC", nativeQuery = true)
    List<VacacionesAjuste> deEmpleado(@Param("empleadoId") Long empleadoId);
}
