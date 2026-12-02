package mx.com.checador.domain.checada;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.Immutable;
import org.hibernate.generator.EventType;

import java.time.Instant;

/** Decisión de RH sobre una checada marcada para revisión. Solo se inserta. */
@Getter
@Setter
@Entity
@Immutable
@Table(name = "checada_revision")
public class ChecadaRevision {

    public enum Estado { CONFIRMADA, RECHAZADA }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "checada_revision_id")
    private Long checadaRevisionId;

    @Column(name = "empresa_id", nullable = false)
    private Long empresaId;

    @Column(name = "checada_id", nullable = false, unique = true)
    private Long checadaId;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado", nullable = false)
    private Estado estado;

    @Column(name = "comentario")
    private String comentario;

    @Column(name = "revisado_por", nullable = false)
    private Long revisadoPor;

    @Generated(event = EventType.INSERT)
    @Column(name = "creado_en", insertable = false, updatable = false)
    private Instant creadoEn;
}
