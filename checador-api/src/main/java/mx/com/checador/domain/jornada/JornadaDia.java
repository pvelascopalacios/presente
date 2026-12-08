package mx.com.checador.domain.jornada;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

/** Cálculo de la jornada de un empleado en un día. Derivado de las checadas: se recalcula. */
@Getter
@Setter
@Entity
@Table(name = "jornada_dia")
public class JornadaDia {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "jornada_dia_id")
    private Long jornadaDiaId;

    @Column(name = "empresa_id", nullable = false)
    private Long empresaId;

    @Column(name = "empleado_id", nullable = false)
    private Long empleadoId;

    @Column(name = "fecha", nullable = false)
    private LocalDate fecha;

    @Column(name = "sucursal_id", nullable = false)
    private Long sucursalId;

    @Column(name = "turno_id")
    private Long turnoId;

    /** Incidencia aprobada que cubre el día (solo cuando el estado es INCIDENCIA). */
    @Column(name = "incidencia_id")
    private Long incidenciaId;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado", nullable = false)
    private EstadoJornada estado;

    @Column(name = "entrada")
    private Instant entrada;

    @Column(name = "salida")
    private Instant salida;

    @Column(name = "checadas", nullable = false)
    private Short checadas = 0;

    @Column(name = "minutos_trabajados", nullable = false)
    private Integer minutosTrabajados = 0;

    @Column(name = "minutos_comida", nullable = false)
    private Integer minutosComida = 0;

    @Column(name = "minutos_ordinarios", nullable = false)
    private Integer minutosOrdinarios = 0;

    @Column(name = "minutos_extra", nullable = false)
    private Integer minutosExtra = 0;

    @Column(name = "minutos_descanso_trabajado", nullable = false)
    private Integer minutosDescansoTrabajado = 0;

    @Column(name = "minutos_retardo", nullable = false)
    private Integer minutosRetardo = 0;

    @Column(name = "minutos_salida_anticipada", nullable = false)
    private Integer minutosSalidaAnticipada = 0;

    @Column(name = "calculado_en", nullable = false)
    private Instant calculadoEn;

    /** Comida checada del día: salida a comer y regreso. */
    @Column(name = "comida_inicio")
    private Instant comidaInicio;

    @Column(name = "comida_fin")
    private Instant comidaFin;

    @Column(name = "minutos_comida_exceso", nullable = false)
    private Integer minutosComidaExceso = 0;

    @Column(name = "comida_no_checada", nullable = false)
    private Boolean comidaNoChecada = Boolean.FALSE;

    /** Con aprobación de extra: POR_APROBAR, APROBADA, PARCIAL o NO_AUTORIZADA; null si no se pide. */
    @Column(name = "extra_estado")
    private String extraEstado;

    /** Con aprobación de extra: lo que pasa a nómina (null mientras está por aprobar). */
    @Column(name = "minutos_extra_aprobados")
    private Integer minutosExtraAprobados;

    /** Extra que va a nómina: toda si no se pide aprobación; si se pide, solo la aprobada. */
    public int extraPagable() {
        if (extraEstado == null) {
            return minutosExtra == null ? 0 : minutosExtra;
        }
        return minutosExtraAprobados == null ? 0 : minutosExtraAprobados;
    }

    /** Extra que espera revisión del jefe. */
    public int extraPorAprobar() {
        return "POR_APROBAR".equals(extraEstado) && minutosExtra != null ? minutosExtra : 0;
    }

    /** Extra que el jefe no autorizó (toda o la parte recortada). */
    public int extraNoAutorizada() {
        if (extraEstado == null || "POR_APROBAR".equals(extraEstado) || minutosExtra == null) {
            return 0;
        }
        return Math.max(0, minutosExtra - (minutosExtraAprobados == null ? 0 : minutosExtraAprobados));
    }
}
