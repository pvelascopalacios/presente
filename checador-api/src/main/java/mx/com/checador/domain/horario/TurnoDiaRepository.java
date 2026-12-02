package mx.com.checador.domain.horario;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface TurnoDiaRepository extends JpaRepository<TurnoDia, Long> {

    @Query(value = "SELECT * FROM turno_dia WHERE turno_id = :turnoId ORDER BY dia_semana", nativeQuery = true)
    List<TurnoDia> porTurno(@Param("turnoId") Long turnoId);

    @Query(value = "SELECT * FROM turno_dia ORDER BY turno_id, dia_semana", nativeQuery = true)
    List<TurnoDia> todos();

    /** Se ejecuta de inmediato, antes de insertar los días nuevos (evita choque con la llave única). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "DELETE FROM turno_dia WHERE turno_id = :turnoId", nativeQuery = true)
    int borrarPorTurno(@Param("turnoId") Long turnoId);
}
