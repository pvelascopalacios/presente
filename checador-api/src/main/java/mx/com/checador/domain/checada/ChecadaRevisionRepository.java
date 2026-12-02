package mx.com.checador.domain.checada;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface ChecadaRevisionRepository extends JpaRepository<ChecadaRevision, Long> {

    @Query(value = "SELECT * FROM checada_revision WHERE checada_id IN (:ids)", nativeQuery = true)
    List<ChecadaRevision> deChecadas(@Param("ids") Collection<Long> ids);

    @Query(value = "SELECT count(*) > 0 FROM checada_revision WHERE checada_id = :checadaId", nativeQuery = true)
    boolean existeParaChecada(@Param("checadaId") Long checadaId);
}
