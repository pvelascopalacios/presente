package mx.com.checador.domain.rostro;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.Immutable;
import org.hibernate.generator.EventType;

import java.math.BigDecimal;
import java.time.Instant;

/** Plantilla facial cifrada. Se inserta o se borra; nunca se edita. */
@Getter
@Setter
@Entity
@Immutable
@Table(name = "empleado_rostro")
public class EmpleadoRostro {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "empleado_rostro_id")
    private Long empleadoRostroId;

    @Column(name = "empresa_id", nullable = false)
    private Long empresaId;

    @Column(name = "empleado_id", nullable = false)
    private Long empleadoId;

    @Column(name = "modelo", nullable = false)
    private String modelo;

    @Column(name = "dimension", nullable = false)
    private Short dimension;

    @Column(name = "embedding_cifrado", nullable = false)
    private byte[] embeddingCifrado;

    @Column(name = "calidad", precision = 4, scale = 3)
    private BigDecimal calidad;

    @Column(name = "angulo")
    private String angulo;

    @Column(name = "origen", nullable = false)
    private String origen = "ALTA";

    @Column(name = "dispositivo_id")
    private Long dispositivoId;

    @Generated(event = EventType.INSERT)
    @Column(name = "creado_en", insertable = false, updatable = false)
    private Instant creadoEn;
}
