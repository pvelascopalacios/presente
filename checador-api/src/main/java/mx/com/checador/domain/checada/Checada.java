package mx.com.checador.domain.checada;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.Immutable;
import org.hibernate.generator.EventType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Registro inalterable de entrada o salida. Solo se inserta.
 * La base fija ts_servidor, folio y hash (trigger fn_checada_antes_insertar).
 */
@Getter
@Setter
@Entity
@Immutable
@Table(name = "checada")
public class Checada {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "checada_id")
    private Long checadaId;

    @Column(name = "empresa_id", nullable = false)
    private Long empresaId;

    @Column(name = "empleado_id", nullable = false)
    private Long empleadoId;

    @Column(name = "sucursal_id", nullable = false)
    private Long sucursalId;

    @Column(name = "dispositivo_id")
    private Long dispositivoId;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo", nullable = false)
    private TipoChecada tipo;

    @Enumerated(EnumType.STRING)
    @Column(name = "metodo", nullable = false)
    private MetodoRegistro metodo;

    /** Momento que cuenta para la jornada. */
    @Column(name = "ts_checada", nullable = false)
    private Instant tsChecada;

    @Column(name = "ts_dispositivo")
    private Instant tsDispositivo;

    @Generated(event = EventType.INSERT)
    @Column(name = "ts_servidor", insertable = false, updatable = false)
    private Instant tsServidor;

    @Column(name = "sin_conexion", nullable = false)
    private Boolean sinConexion = Boolean.FALSE;

    @Column(name = "score_rostro", precision = 5, scale = 4)
    private BigDecimal scoreRostro;

    /** Gesto de la prueba de vida que pasó al checar (PARPADEO, GIRO, SONRISA). null: no se pidió. */
    @Column(name = "prueba_vida")
    private String pruebaVida;

    @Column(name = "foto_s3_key")
    private String fotoS3Key;

    @Column(name = "requiere_revision", nullable = false)
    private Boolean requiereRevision = Boolean.FALSE;

    @Column(name = "motivo_revision")
    private String motivoRevision;

    @Column(name = "offline_uuid", nullable = false)
    private UUID offlineUuid;

    @Column(name = "correccion_id")
    private Long correccionId;

    @Generated(event = EventType.INSERT)
    @Column(name = "folio_num", insertable = false, updatable = false)
    private Long folioNum;

    @Generated(event = EventType.INSERT)
    @Column(name = "folio", insertable = false, updatable = false)
    private String folio;

    @Generated(event = EventType.INSERT)
    @Column(name = "hash_anterior", insertable = false, updatable = false)
    private String hashAnterior;

    @Generated(event = EventType.INSERT)
    @Column(name = "hash", insertable = false, updatable = false)
    private String hash;
}
