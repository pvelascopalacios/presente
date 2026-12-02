package mx.com.checador.domain.horario;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface TurnoRepository extends JpaRepository<Turno, Long> {

    @Query(value = "SELECT * FROM turno ORDER BY activo DESC, nombre", nativeQuery = true)
    List<Turno> listar();
}
