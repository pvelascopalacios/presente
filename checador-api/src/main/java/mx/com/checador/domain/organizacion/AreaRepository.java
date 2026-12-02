package mx.com.checador.domain.organizacion;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface AreaRepository extends JpaRepository<Area, Long> {

    @Query(value = "SELECT * FROM area ORDER BY activo DESC, nombre", nativeQuery = true)
    List<Area> listar();
}
