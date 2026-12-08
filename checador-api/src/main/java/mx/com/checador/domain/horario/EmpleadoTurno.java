package mx.com.checador.domain.horario;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Turno asignado con vigencia. PostgreSQL impide traslapes (constraint ex_empleado_turno_traslape):
 * para cambiar de turno se cierra la vigencia actual y se abre una nueva.
 * La columna generada "vigencia" (daterange) no se mapea.
 */
@Getter
@Setter
@Entity
@Table(name = "empleado_turno")
public class EmpleadoTurno {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "empleado_turno_id")
    private Long empleadoTurnoId;

    @Column(name = "empresa_id", nullable = false)
    private Long empresaId;

    @Column(name = "empleado_id", nullable = false)
    private Long empleadoId;

    /** Turno fijo; null si está en un rol rotativo. */
    @Column(name = "turno_id")
    private Long turnoId;

    /** Grupo de un rol rotativo; null si tiene turno fijo. */
    @Column(name = "rol_grupo_id")
    private Long rolGrupoId;

    @Column(name = "vigente_desde", nullable = false)
    private LocalDate vigenteDesde;

    /** NULL = vigente sin fecha de término. */
    @Column(name = "vigente_hasta")
    private LocalDate vigenteHasta;

    @Column(name = "creado_por")
    private Long creadoPor;

    @Generated(event = EventType.INSERT)
    @Column(name = "creado_en", insertable = false, updatable = false)
    private Instant creadoEn;
}
