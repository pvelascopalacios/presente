package mx.com.checador.domain.acuerdo;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import mx.com.checador.domain.empleado.MetodoChecada;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.generator.EventType;
import org.hibernate.type.SqlTypes;

import java.net.InetAddress;
import java.time.Instant;

/** Firma del acuerdo por un empleado. Inalterable; la base pone fecha y hash de firma. */
@Getter
@Setter
@Entity
@Immutable
@Table(name = "empleado_acuerdo")
public class EmpleadoAcuerdo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "empleado_acuerdo_id")
    private Long empleadoAcuerdoId;

    @Column(name = "empresa_id", nullable = false)
    private Long empresaId;

    @Column(name = "empleado_id", nullable = false)
    private Long empleadoId;

    @Column(name = "acuerdo_version_id", nullable = false)
    private Long acuerdoVersionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "metodo_elegido", nullable = false)
    private MetodoChecada metodoElegido;

    @Column(name = "consentimiento_biometrico", nullable = false)
    private Boolean consentimientoBiometrico;

    @Generated(event = EventType.INSERT)
    @Column(name = "firmado_en", insertable = false, updatable = false)
    private Instant firmadoEn;

    @Column(name = "dispositivo_id")
    private Long dispositivoId;

    @JdbcTypeCode(SqlTypes.INET)
    @Column(name = "ip")
    private InetAddress ip;

    @Column(name = "user_agent")
    private String userAgent;

    @Generated(event = EventType.INSERT)
    @Column(name = "hash_firma", insertable = false, updatable = false)
    private String hashFirma;
}
