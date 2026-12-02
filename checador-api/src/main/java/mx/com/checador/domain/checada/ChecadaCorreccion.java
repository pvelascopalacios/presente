package mx.com.checador.domain.checada;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

import java.time.Instant;

/** Solicitud de alta o anulación de una checada. Una vez resuelta, la base impide cambiarla. */
@Getter
@Setter
@Entity
@Table(name = "checada_correccion")
public class ChecadaCorreccion {

    public enum Tipo { ALTA, ANULACION }

    public enum Estado { SOLICITADA, APROBADA, RECHAZADA }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "checada_correccion_id")
    private Long checadaCorreccionId;

    @Column(name = "empresa_id", nullable = false)
    private Long empresaId;

    @Column(name = "empleado_id", nullable = false)
    private Long empleadoId;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo", nullable = false)
    private Tipo tipo;

    @Column(name = "checada_id")
    private Long checadaId;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_checada")
    private TipoChecada tipoChecada;

    @Column(name = "ts_propuesto")
    private Instant tsPropuesto;

    @Column(name = "motivo", nullable = false)
    private String motivo;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado", nullable = false)
    private Estado estado = Estado.SOLICITADA;

    @Column(name = "solicitado_por", nullable = false)
    private Long solicitadoPor;

    @Column(name = "resuelto_por")
    private Long resueltoPor;

    @Column(name = "resuelto_en")
    private Instant resueltoEn;

    @Column(name = "comentario_resolucion")
    private String comentarioResolucion;

    /** Corrección de hora directa: la checada original que esta ALTA reemplaza (se anula aparte). */
    @Column(name = "reemplaza_checada_id", updatable = false)
    private Long reemplazaChecadaId;

    @Generated(event = EventType.INSERT)
    @Column(name = "creado_en", insertable = false, updatable = false)
    private Instant creadoEn;
}
