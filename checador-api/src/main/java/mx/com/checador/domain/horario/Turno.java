package mx.com.checador.domain.horario;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;

@Getter
@Setter
@Entity
@Table(name = "turno")
public class Turno {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "turno_id")
    private Long turnoId;

    @Column(name = "empresa_id", nullable = false)
    private Long empresaId;

    @Column(name = "nombre", nullable = false)
    private String nombre;

    @Column(name = "hora_entrada", nullable = false)
    private LocalTime horaEntrada;

    @Column(name = "hora_salida", nullable = false)
    private LocalTime horaSalida;

    /** Columna generada por PostgreSQL: hora_salida <= hora_entrada. */
    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "cruza_medianoche", insertable = false, updatable = false)
    private Boolean cruzaMedianoche;

    @Column(name = "tolerancia_min", nullable = false)
    private Short toleranciaMin = 10;

    @Column(name = "comida_min", nullable = false)
    private Short comidaMin = 60;

    /** FIJA: se descuenta comidaMin. CHECADA: se checa salida y regreso de comida. */
    @Column(name = "comida_modo", nullable = false)
    private String comidaModo = "FIJA";

    /** Minutos de gracia al regresar de comer antes de marcar "comida larga". */
    @Column(name = "comida_tolerancia_min", nullable = false)
    private Short comidaToleranciaMin = 10;

    /** Con comida checada: entre qué horas se sale a comer. */
    @Column(name = "comida_desde")
    private java.time.LocalTime comidaDesde;

    @Column(name = "comida_hasta")
    private java.time.LocalTime comidaHasta;

    /** FIJO, DIA (horas al día con rango de entrada) o SEMANA (horas a la semana). */
    @Column(name = "horario_tipo", nullable = false)
    private String horarioTipo = "FIJO";

    /** DIA: hasta qué hora se puede entrar sin retardo (desde = hora_entrada). */
    @Column(name = "entrada_hasta")
    private java.time.LocalTime entradaHasta;

    /** DIA: minutos de trabajo al día (sin comida). */
    @Column(name = "minutos_dia")
    private Short minutosDia;

    /** SEMANA: minutos de trabajo a la semana. */
    @Column(name = "minutos_semana")
    private Short minutosSemana;

    @Column(name = "activo", nullable = false)
    private Boolean activo = Boolean.TRUE;

    @Generated(event = EventType.INSERT)
    @Column(name = "creado_en", insertable = false, updatable = false)
    private Instant creadoEn;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "actualizado_en", insertable = false, updatable = false)
    private Instant actualizadoEn;

    /** Minutos de jornada ordinaria del turno (sin comida). */
    /** Diurna, nocturna o mixta según el horario (art. 60 LFT). */
    public TipoJornada tipoJornada() {
        return TipoJornada.de(horaEntrada, horaSalida);
    }

    /** Jornada ordinaria del día: la del turno, sin pasar del máximo legal de su tipo (art. 61). */
    public int minutosOrdinariosDia() {
        return (int) Math.min(minutosJornada(), tipoJornada().maxMinutosDia());
    }

    public boolean comidaChecada() {
        return "CHECADA".equals(comidaModo) && comidaDesde != null && comidaHasta != null;
    }

    /**
     * Con comida checada: una salida a esta hora es la salida a comer (dentro del rango de comida
     * y antes de la hora de salida del turno). Solo para turnos que no cruzan la medianoche.
     */
    public boolean esHoraDeComida(java.time.LocalTime hora) {
        if (!comidaChecada() || Boolean.TRUE.equals(cruzaMedianoche) || es24Horas()) {
            return false;
        }
        boolean enRango = comidaDesde.isBefore(comidaHasta)
                ? !hora.isBefore(comidaDesde) && !hora.isAfter(comidaHasta)
                : !hora.isBefore(comidaDesde) || !hora.isAfter(comidaHasta);
        return enRango && hora.isBefore(horaSalida);
    }

    /** Entrada y salida a la misma hora: turno de 24 horas (sale al día siguiente). */
    public boolean es24Horas() {
        return horaEntrada != null && horaEntrada.equals(horaSalida);
    }

    /**
     * Cuántas horas puede pasar entre una entrada y su salida para contarlas como el mismo turno.
     * Para turnos largos (18 h o más, como los de 24 h) se da el turno completo más 4 horas de margen.
     */
    public static long horasMaximas(Turno t, long porDefecto) {
        if (t == null || t.porSemana()) {
            return porDefecto;
        }
        long duracion = t.minutosJornada() + (t.getComidaMin() == null ? 0 : t.getComidaMin());
        if (duracion < 18 * 60) {
            return porDefecto;
        }
        return Math.max(porDefecto, (duracion + 59) / 60 + 4);
    }

    /** Horario flexible (por día o por semana). */
    public boolean flexible() {
        return porDia() || porSemana();
    }

    public boolean porDia() {
        return "DIA".equals(horarioTipo);
    }

    public boolean porSemana() {
        return "SEMANA".equals(horarioTipo);
    }

    /**
     * Hasta qué hora se puede entrar sin retardo: fijo = entrada + tolerancia; por día = fin del rango de entrada;
     * por semana = null (no hay retardos).
     */
    public java.time.LocalTime limiteEntrada() {
        if (porSemana()) {
            return null;
        }
        if (porDia()) {
            return entradaHasta;
        }
        return horaEntrada.plusMinutes(toleranciaMin == null ? 0 : toleranciaMin);
    }

    /** Cómo se describe el horario en pantallas y reportes. */
    public String horario() {
        java.time.format.DateTimeFormatter hh = java.time.format.DateTimeFormatter.ofPattern("HH:mm");
        if (porSemana()) {
            return "flexible " + horas(minutosSemana) + " h/semana";
        }
        if (porDia()) {
            return "flexible " + horas(minutosDia) + " h/día, entra " + hh.format(horaEntrada) + "–" + hh.format(entradaHasta);
        }
        return hh.format(horaEntrada) + "–" + hh.format(horaSalida);
    }

    private static String horas(Short minutos) {
        int m = minutos == null ? 0 : minutos;
        return m % 60 == 0 ? String.valueOf(m / 60) : String.format("%d:%02d", m / 60, m % 60);
    }

    /** Minutos de jornada ordinaria del día. Por semana no hay jornada diaria (0): se mide la semana. */
    public long minutosJornada() {
        if (porDia()) {
            return minutosDia;
        }
        if (porSemana()) {
            return 0;
        }
        return minutosJornadaFija();
    }

    private long minutosJornadaFija() {
        Duration bruto = Duration.between(horaEntrada, horaSalida);
        if (bruto.isNegative() || bruto.isZero()) {
            bruto = bruto.plusHours(24);
        }
        return bruto.toMinutes() - comidaMin;
    }
}
