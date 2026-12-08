package mx.com.checador.domain.organizacion;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

import java.time.Instant;

@Getter
@Setter
@Entity
@Table(name = "sucursal")
public class Sucursal {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "sucursal_id")
    private Long sucursalId;

    @Column(name = "empresa_id", nullable = false)
    private Long empresaId;

    @Column(name = "nombre", nullable = false)
    private String nombre;

    @Column(name = "direccion")
    private String direccion;

    /** NULL = usa la zona horaria de la empresa. */
    @Column(name = "zona_horaria")
    private String zonaHoraria;

    /** Registro patronal (IMSS) por defecto de su gente; null = sin capturar. */
    @Column(name = "registro_patronal_id")
    private Long registroPatronalId;

    /** Punto de la sucursal para la zona de checado; null = sin capturar. */
    @Column(name = "latitud")
    private java.math.BigDecimal latitud;

    @Column(name = "longitud")
    private java.math.BigDecimal longitud;

    /** Radio de la zona de checado, en metros (50 a 5000). */
    @Column(name = "zona_radio_m", nullable = false)
    private Integer zonaRadioM = 150;

    /** APAGADA, MARCAR o BLOQUEAR. Solo aplica a celulares. */
    @Column(name = "zona_modo", nullable = false)
    private String zonaModo = "APAGADA";

    @Column(name = "activo", nullable = false)
    private Boolean activo = Boolean.TRUE;

    @Generated(event = EventType.INSERT)
    @Column(name = "creado_en", insertable = false, updatable = false)
    private Instant creadoEn;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "actualizado_en", insertable = false, updatable = false)
    private Instant actualizadoEn;
}
