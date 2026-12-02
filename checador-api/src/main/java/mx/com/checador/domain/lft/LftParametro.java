package mx.com.checador.domain.lft;

import jakarta.persistence.*;
import lombok.Getter;
import org.hibernate.annotations.Immutable;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Límites legales de jornada vigentes a partir de una fecha (reforma LFT, DOF 01/05/2026).
 * Solo lectura para la app: los cambia una migración.
 */
@Getter
@Entity
@Immutable
@Table(name = "lft_parametro")
public class LftParametro {

    @Id
    @Column(name = "lft_parametro_id")
    private Long lftParametroId;

    @Column(name = "vigente_desde", nullable = false)
    private LocalDate vigenteDesde;

    @Column(name = "jornada_max_semanal", nullable = false, precision = 4, scale = 1)
    private BigDecimal jornadaMaxSemanal;

    /** Horas extra por semana pagadas al doble (art. 66). */
    @Column(name = "extra_max_semanal", nullable = false, precision = 4, scale = 1)
    private BigDecimal extraMaxSemanal;

    @Column(name = "extra_max_horas_dia", nullable = false, precision = 3, scale = 1)
    private BigDecimal extraMaxHorasDia;

    @Column(name = "extra_max_dias_semana", nullable = false)
    private Short extraMaxDiasSemana;

    /** Prolongación por encima del art. 66, pagada al triple (art. 68). */
    @Column(name = "excedente_max_semanal", nullable = false, precision = 3, scale = 1)
    private BigDecimal excedenteMaxSemanal;

    /** Ordinaria + extraordinaria por día (art. 68). */
    @Column(name = "jornada_total_max_dia", nullable = false, precision = 4, scale = 1)
    private BigDecimal jornadaTotalMaxDia;

    @Column(name = "dias_trabajo_por_descanso", nullable = false)
    private Short diasTrabajoPorDescanso;

    @Column(name = "fuente", nullable = false)
    private String fuente;
}
