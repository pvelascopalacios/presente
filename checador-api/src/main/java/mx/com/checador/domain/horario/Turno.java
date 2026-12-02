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

    public long minutosJornada() {
        Duration bruto = Duration.between(horaEntrada, horaSalida);
        if (bruto.isNegative() || bruto.isZero()) {
            bruto = bruto.plusHours(24);
        }
        return bruto.toMinutes() - comidaMin;
    }
}
