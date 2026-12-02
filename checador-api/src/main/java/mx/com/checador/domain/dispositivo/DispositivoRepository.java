package mx.com.checador.domain.dispositivo;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DispositivoRepository extends JpaRepository<Dispositivo, Long> {

    /** Tablets y celulares de cuadrilla (los celulares personales se ven en la ficha de cada empleado). */
    @Query(value = "SELECT * FROM dispositivo WHERE tipo <> 'PERSONAL' ORDER BY activo DESC, codigo", nativeQuery = true)
    List<Dispositivo> listar();

    /** El celular personal del empleado (uno por empleado; se reutiliza al volver a vincular). */
    @Query(value = "SELECT * FROM dispositivo WHERE empleado_id = :empleadoId ORDER BY activo DESC, dispositivo_id DESC LIMIT 1",
            nativeQuery = true)
    Optional<Dispositivo> personalDe(@Param("empleadoId") Long empleadoId);
}
