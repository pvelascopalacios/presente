package mx.com.checador.domain.incidencia;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

import java.time.Instant;
import java.time.LocalDate;

/** Día o periodo que justifica la ausencia de un empleado. Nunca se borra: se rechaza o se cancela. */
@Getter
@Setter
@Entity
@Table(name = "incidencia")
public class Incidencia {

    public enum Estado { SOLICITADA, APROBADA, RECHAZADA, CANCELADA }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "incidencia_id")
    private Long incidenciaId;

    @Column(name = "empresa_id", nullable = false)
    private Long empresaId;

    @Column(name = "empleado_id", nullable = false)
    private Long empleadoId;

    @Column(name = "tipo_incidencia_id", nullable = false)
    private Long tipoIncidenciaId;

    @Column(name = "fecha_inicio", nullable = false)
    private LocalDate fechaInicio;

    @Column(name = "fecha_fin", nullable = false)
    private LocalDate fechaFin;

    @Column(name = "dias_laborables", nullable = false)
    private Short diasLaborables;

    @Column(name = "folio")
    private String folio;

    @Column(name = "motivo", nullable = false)
    private String motivo;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado", nullable = false)
    private Estado estado;

    /** Usuario del panel que la pidió; null cuando la pidió el empleado desde su portal. */
    @Column(name = "solicitado_por")
    private Long solicitadoPor;

    @Column(name = "solicitado_por_empleado", nullable = false)
    private Boolean solicitadoPorEmpleado = false;

    @Column(name = "cancelado_por_empleado", nullable = false)
    private Boolean canceladoPorEmpleado = false;

    @Column(name = "resuelto_por")
    private Long resueltoPor;

    @Column(name = "resuelto_en")
    private Instant resueltoEn;

    @Column(name = "comentario_resolucion")
    private String comentarioResolucion;

    @Column(name = "cancelado_por")
    private Long canceladoPor;

    @Column(name = "cancelado_en")
    private Instant canceladoEn;

    @Column(name = "motivo_cancelacion")
    private String motivoCancelacion;

    @Generated(event = EventType.INSERT)
    @Column(name = "creado_en", insertable = false, updatable = false)
    private Instant creadoEn;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "actualizado_en", insertable = false, updatable = false)
    private Instant actualizadoEn;
}
