package mx.com.checador.domain.empleado;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

import java.time.Instant;
import java.time.LocalDate;

@Getter
@Setter
@Entity
@Table(name = "empleado")
public class Empleado {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "empleado_id")
    private Long empleadoId;

    @Column(name = "empresa_id", nullable = false)
    private Long empresaId;

    /** Solo dígitos, hasta 8. Es lo que el empleado teclea en el kiosco. */
    @Column(name = "numero_empleado", nullable = false)
    private String numeroEmpleado;

    @Column(name = "nombre", nullable = false)
    private String nombre;

    @Column(name = "apellido_paterno", nullable = false)
    private String apellidoPaterno;

    @Column(name = "apellido_materno")
    private String apellidoMaterno;

    @Column(name = "correo")
    private String correo;

    @Column(name = "telefono")
    private String telefono;

    /** Base para la antigüedad y los días de vacaciones. */
    @Column(name = "fecha_ingreso", nullable = false)
    private LocalDate fechaIngreso;

    @Column(name = "fecha_baja")
    private LocalDate fechaBaja;

    @Column(name = "sucursal_id", nullable = false)
    private Long sucursalId;

    @Column(name = "area_id")
    private Long areaId;

    @Column(name = "puesto_id")
    private Long puestoId;

    @Column(name = "jefe_id")
    private Long jefeId;

    /** BCrypt del PIN. Nunca se expone en DTOs. */
    @Column(name = "pin_hash")
    private String pinHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "metodo_checada", nullable = false)
    private MetodoChecada metodoChecada = MetodoChecada.FACIAL;

    @Column(name = "pin_intentos", nullable = false)
    private Short pinIntentos = 0;

    @Column(name = "pin_bloqueado_hasta")
    private Instant pinBloqueadoHasta;

    @Column(name = "activo", nullable = false)
    private Boolean activo = Boolean.TRUE;

    /** Cuándo RH depuró las fotos de evidencia (un año después de la baja, art. 804 LFT). */
    @Column(name = "fotos_depuradas_en")
    private Instant fotosDepuradasEn;

    /** Registro patronal propio; null = el de su sucursal. */
    @Column(name = "registro_patronal_id")
    private Long registroPatronalId;

    /** Número de Seguridad Social (11 dígitos). */
    @Column(name = "nss")
    private String nss;

    @Column(name = "curp")
    private String curp;

    @Column(name = "rfc")
    private String rfc;

    @Generated(event = EventType.INSERT)
    @Column(name = "creado_en", insertable = false, updatable = false)
    private Instant creadoEn;

    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(name = "actualizado_en", insertable = false, updatable = false)
    private Instant actualizadoEn;

    public String getNombreCompleto() {
        return apellidoMaterno == null || apellidoMaterno.isBlank()
                ? nombre + " " + apellidoPaterno
                : nombre + " " + apellidoPaterno + " " + apellidoMaterno;
    }
}
