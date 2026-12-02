package mx.com.checador.domain.auth;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    @Query(value = "SELECT * FROM refresh_token WHERE jti = :jti", nativeQuery = true)
    Optional<RefreshToken> findByJti(@Param("jti") UUID jti);

    /** Revoca todas las sesiones activas de un usuario. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE refresh_token
            SET revocado_en = :ahora
            WHERE usuario_id = :usuarioId AND revocado_en IS NULL
            """, nativeQuery = true)
    int revocarTodos(@Param("usuarioId") Long usuarioId, @Param("ahora") Instant ahora);
}
