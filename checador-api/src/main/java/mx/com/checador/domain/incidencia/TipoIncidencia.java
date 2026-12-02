package mx.com.checador.domain.incidencia;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

import java.time.Instant;

/** Catálogo de tipos de incidencia de la empresa (vacaciones, permisos, incapacidades…). */
@Getter
@Setter
@Entity
@Table(name = "tipo_incidencia")
public class TipoIncidencia {

    public static final String VACACIONES = "VACACIONES";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "tipo_incidencia_id")
    private Long tipoIncidenciaId;

    @Column(name = "empresa_id", nullable = false)
    private Long empresaId;

    @Column(name = "clave", nullable = false)
    private String clave;

    @Column(name = "nombre", nullable = false)
    private String nombre;

    @Column(name = "con_goce", nullable = false)
    private Boolean conGoce;

    @Column(name = "descuenta_vacaciones", nullable = false)
    private Boolean descuentaVacaciones = Boolean.FALSE;

    @Column(name = "requiere_folio", nullable = false)
    private Boolean requiereFolio = Boolean.FALSE;

    @Column(name = "activo", nullable = false)
    private Boolean activo = Boolean.TRUE;

    @Generated(event = EventType.INSERT)
    @Column(name = "creado_en", insertable = false, updatable = false)
    private Instant creadoEn;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "actualizado_en", insertable = false, updatable = false)
    private Instant actualizadoEn;
}
