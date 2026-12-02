package mx.com.checador.domain.rostro;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

import java.time.Instant;

@Getter
@Setter
@Entity
@Table(name = "enrolamiento_codigo")
public class EnrolamientoCodigo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "enrolamiento_codigo_id")
    private Long enrolamientoCodigoId;

    @Column(name = "empresa_id", nullable = false)
    private Long empresaId;

    @Column(name = "empleado_id", nullable = false)
    private Long empleadoId;

    @Column(name = "codigo_hash", nullable = false)
    private String codigoHash;

    @Column(name = "expira_en", nullable = false)
    private Instant expiraEn;

    @Column(name = "usado_en")
    private Instant usadoEn;

    @Column(name = "dispositivo_id")
    private Long dispositivoId;

    @Column(name = "creado_por", nullable = false)
    private Long creadoPor;

    @Generated(event = EventType.INSERT)
    @Column(name = "creado_en", insertable = false, updatable = false)
    private Instant creadoEn;
}
