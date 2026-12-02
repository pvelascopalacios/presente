package mx.com.checador.domain.incidencia;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.Immutable;
import org.hibernate.generator.EventType;

import java.time.Instant;

/** Ajuste al saldo de vacaciones (saldo inicial, días tomados antes del sistema). Solo se inserta. */
@Getter
@Setter
@Entity
@Immutable
@Table(name = "vacaciones_ajuste")
public class VacacionesAjuste {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "vacaciones_ajuste_id")
    private Long vacacionesAjusteId;

    @Column(name = "empresa_id", nullable = false)
    private Long empresaId;

    @Column(name = "empleado_id", nullable = false)
    private Long empleadoId;

    @Column(name = "dias", nullable = false)
    private Short dias;

    @Column(name = "motivo", nullable = false)
    private String motivo;

    @Column(name = "creado_por", nullable = false)
    private Long creadoPor;

    @Generated(event = EventType.INSERT)
    @Column(name = "creado_en", insertable = false, updatable = false)
    private Instant creadoEn;
}
