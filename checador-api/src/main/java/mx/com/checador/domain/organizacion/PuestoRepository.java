package mx.com.checador.domain.organizacion;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface PuestoRepository extends JpaRepository<Puesto, Long> {

    @Query(value = "SELECT * FROM puesto ORDER BY activo DESC, nombre", nativeQuery = true)
    List<Puesto> listar();
}
