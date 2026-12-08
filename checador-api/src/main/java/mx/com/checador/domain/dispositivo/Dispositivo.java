package mx.com.checador.domain.dispositivo;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

import java.time.Instant;

@Getter
@Setter
@Entity
@Table(name = "dispositivo")
public class Dispositivo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "dispositivo_id")
    private Long dispositivoId;

    @Column(name = "empresa_id", nullable = false)
    private Long empresaId;

    @Column(name = "sucursal_id", nullable = false)
    private Long sucursalId;

    /** Ej.: ENT-01. Mayúsculas, números y guiones. */
    @Column(name = "codigo", nullable = false)
    private String codigo;

    /** Celular personal: el empleado dueño. Las tablets de sucursal lo tienen en null. */
    @Column(name = "empleado_id")
    private Long empleadoId;

    /** TABLET, CUADRILLA o PERSONAL. */
    @Column(name = "tipo", nullable = false)
    private String tipo = "TABLET";

    /** RENTA (se cobra cada mes) o PROPIO (lo compró el cliente). Solo la consola lo cambia. */
    @Column(name = "propiedad", nullable = false)
    private String propiedad = "RENTA";

    @Column(name = "nombre")
    private String nombre;

    @Column(name = "token_hash")
    private String tokenHash;

    @Column(name = "codigo_vinculacion_hash")
    private String codigoVinculacionHash;

    @Column(name = "codigo_vinculacion_expira")
    private Instant codigoVinculacionExpira;

    @Column(name = "vinculado_en")
    private Instant vinculadoEn;

    @Column(name = "version_app")
    private String versionApp;

    @Column(name = "ultima_conexion")
    private Instant ultimaConexion;

    @Column(name = "bateria")
    private Short bateria;

    @Column(name = "pendientes_cola")
    private Integer pendientesCola;

    @Column(name = "activo", nullable = false)
    private Boolean activo = Boolean.TRUE;

    @Generated(event = EventType.INSERT)
    @Column(name = "creado_en", insertable = false, updatable = false)
    private Instant creadoEn;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "actualizado_en", insertable = false, updatable = false)
    private Instant actualizadoEn;

    /** Cuándo volvió a reportar tras más de 5 minutos sin conexión. */
    @Column(name = "conectado_desde")
    private Instant conectadoDesde;

    /** Cuándo bajó la batería de 15 %; null cuando ya pasó de 30 %. */
    @Column(name = "bateria_baja_desde")
    private Instant bateriaBajaDesde;
}
