package mx.com.checador.domain.seguridad;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UsuarioRepository extends JpaRepository<Usuario, Long> {

    Optional<Usuario> findByEmpleadoId(Long empleadoId);

    long countByRolAndActivoTrue(Rol rol);
}
