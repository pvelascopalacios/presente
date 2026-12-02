package mx.com.checador.domain.organizacion;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface SucursalRepository extends JpaRepository<Sucursal, Long> {

    @Query(value = "SELECT * FROM sucursal ORDER BY activo DESC, nombre", nativeQuery = true)
    List<Sucursal> listar();
}
