package mx.com.checador.domain.horario;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface DiaFestivoRepository extends JpaRepository<DiaFestivo, Long> {

    @Query(value = """
            SELECT *
            FROM dia_festivo
            WHERE fecha BETWEEN :desde AND :hasta
            ORDER BY fecha
            """, nativeQuery = true)
    List<DiaFestivo> entre(@Param("desde") LocalDate desde, @Param("hasta") LocalDate hasta);
}
