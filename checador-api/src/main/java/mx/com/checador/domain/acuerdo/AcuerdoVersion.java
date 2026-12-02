package mx.com.checador.domain.acuerdo;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.Immutable;
import org.hibernate.generator.EventType;

import java.time.Instant;
import java.time.LocalDate;

/** Versión del acuerdo de registro. Inalterable: un cambio de texto es una versión nueva. */
@Getter
@Setter
@Entity
@Immutable
@Table(name = "acuerdo_version")
public class AcuerdoVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "acuerdo_version_id")
    private Long acuerdoVersionId;

    @Column(name = "empresa_id", nullable = false)
    private Long empresaId;

    @Column(name = "version", nullable = false)
    private String version;

    @Column(name = "titulo", nullable = false)
    private String titulo;

    @Column(name = "texto", nullable = false)
    private String texto;

    @Generated(event = EventType.INSERT)
    @Column(name = "texto_hash", insertable = false, updatable = false)
    private String textoHash;

    @Column(name = "pdf_s3_key")
    private String pdfS3Key;

    @Column(name = "vigente_desde", nullable = false)
    private LocalDate vigenteDesde;

    /** Aviso de privacidad incluido en esta versión del acuerdo (V12). */
    @Column(name = "aviso_privacidad_id")
    private Long avisoPrivacidadId;

    @Column(name = "creado_por", nullable = false)
    private Long creadoPor;

    @Generated(event = EventType.INSERT)
    @Column(name = "creado_en", insertable = false, updatable = false)
    private Instant creadoEn;
}
