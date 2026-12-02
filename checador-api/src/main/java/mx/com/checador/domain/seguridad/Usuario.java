package mx.com.checador.domain.seguridad;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

import java.time.Instant;

@Getter
@Setter
@Entity
@Table(name = "usuario")
public class Usuario {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "usuario_id")
    private Long usuarioId;

    @Column(name = "empresa_id", nullable = false)
    private Long empresaId;

    @Column(name = "empleado_id", unique = true)
    private Long empleadoId;

    /** Único en todo el sistema (índice sobre lower(correo)). */
    @Column(name = "correo", nullable = false)
    private String correo;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "rol", nullable = false)
    private Rol rol;

    @Column(name = "activo", nullable = false)
    private Boolean activo = Boolean.TRUE;

    @Column(name = "intentos_fallidos", nullable = false)
    private Short intentosFallidos = 0;

    @Column(name = "bloqueado_hasta")
    private Instant bloqueadoHasta;

    @Column(name = "ultimo_acceso")
    private Instant ultimoAcceso;
    /** Tras alta o restablecimiento por RH: solo puede cambiar su contraseña hasta que lo haga. */
    @Column(name = "debe_cambiar_password", nullable = false)
    private Boolean debeCambiarPassword = Boolean.FALSE;
    /** Solo rol CONTADOR: la cuenta de contador dueña de este usuario sombra. */
    @Column(name = "contador_id")
    private Long contadorId;

    /** Nombre a mostrar en bitácora y correcciones (usuarios sombra de contador). */
    @Column(name = "nombre_mostrado")
    private String nombreMostrado;

    @Column(name = "password_cambiado_en")
    private Instant passwordCambiadoEn;

    @Generated(event = EventType.INSERT)
    @Column(name = "creado_en", insertable = false, updatable = false)
    private Instant creadoEn;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "actualizado_en", insertable = false, updatable = false)
    private Instant actualizadoEn;
}
