package mx.com.checador.domain.seguridad;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.generator.EventType;
import org.hibernate.type.SqlTypes;

import java.net.InetAddress;
import java.time.Instant;

/** Auditoría. Solo se inserta: la base rechaza UPDATE y DELETE. */
@Getter
@Setter
@Entity
@Immutable
@Table(name = "bitacora")
public class Bitacora {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "bitacora_id")
    private Long bitacoraId;

    @Column(name = "empresa_id", nullable = false)
    private Long empresaId;

    @Column(name = "usuario_id")
    private Long usuarioId;

    /** ALTA, CAMBIO, BAJA, LOGIN, EXPORTACION… */
    @Column(name = "accion", nullable = false)
    private String accion;

    @Column(name = "entidad", nullable = false)
    private String entidad;

    @Column(name = "entidad_id")
    private String entidadId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "antes")
    private JsonNode antes;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "despues")
    private JsonNode despues;

    @JdbcTypeCode(SqlTypes.INET)
    @Column(name = "ip")
    private InetAddress ip;

    @Column(name = "user_agent")
    private String userAgent;

    @Generated(event = EventType.INSERT)
    @Column(name = "creado_en", insertable = false, updatable = false)
    private Instant creadoEn;
}
