package mx.com.checador.domain.incidencia;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface TipoIncidenciaRepository extends JpaRepository<TipoIncidencia, Long> {

    @Query(value = "SELECT * FROM tipo_incidencia ORDER BY activo DESC, nombre", nativeQuery = true)
    List<TipoIncidencia> todos();
}
