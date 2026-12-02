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
@Table(name = "empresa")
public class Empresa {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "empresa_id")
    private Long empresaId;

    /** Identificador corto para URLs y el portal, p. ej. "promotora-centro". */
    @Column(name = "clave", nullable = false, unique = true)
    private String clave;

    @Column(name = "razon_social", nullable = false)
    private String razonSocial;

    @Column(name = "nombre_comercial")
    private String nombreComercial;

    @Column(name = "rfc")
    private String rfc;

    @Column(name = "zona_horaria", nullable = false)
    private String zonaHoraria = "America/Mexico_City";

    @Column(name = "aviso_privacidad_url")
    private String avisoPrivacidadUrl;

    @Column(name = "activo", nullable = false)
    private Boolean activo = Boolean.TRUE;

    @Generated(event = EventType.INSERT)
    @Column(name = "creado_en", insertable = false, updatable = false)
    private Instant creadoEn;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "actualizado_en", insertable = false, updatable = false)
    private Instant actualizadoEn;
}
