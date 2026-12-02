package mx.com.checador.domain.jornada;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** Aviso para RH sobre límites de jornada de la LFT o registros incompletos. */
@Getter
@Setter
@Entity
@Table(name = "alerta")
public class Alerta {

    public enum Estado { ABIERTA, ATENDIDA, SIN_EFECTO }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "alerta_id")
    private Long alertaId;

    @Column(name = "empresa_id", nullable = false)
    private Long empresaId;

    @Column(name = "empleado_id", nullable = false)
    private Long empleadoId;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo", nullable = false)
    private TipoAlerta tipo;

    /** El día, o el lunes de la semana en las alertas semanales. */
    @Column(name = "fecha_referencia", nullable = false)
    private LocalDate fechaReferencia;

    @Column(name = "detalle", nullable = false)
    private String detalle;

    @Column(name = "valor", precision = 6, scale = 2)
    private BigDecimal valor;

    @Column(name = "limite", precision = 6, scale = 2)
    private BigDecimal limite;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado", nullable = false)
    private Estado estado = Estado.ABIERTA;

    @Column(name = "nota")
    private String nota;

    @Column(name = "atendida_por")
    private Long atendidaPor;

    @Column(name = "atendida_en")
    private Instant atendidaEn;

    @Generated(event = EventType.INSERT)
    @Column(name = "creado_en", insertable = false, updatable = false)
    private Instant creadoEn;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "actualizado_en", insertable = false, updatable = false)
    private Instant actualizadoEn;
}
