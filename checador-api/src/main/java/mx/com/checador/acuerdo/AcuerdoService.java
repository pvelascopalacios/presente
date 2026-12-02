package mx.com.checador.acuerdo;

import lombok.RequiredArgsConstructor;
import mx.com.checador.acuerdo.dto.AcuerdoDto;
import mx.com.checador.acuerdo.dto.AcuerdoRequest;
import mx.com.checador.acuerdo.dto.FirmaEstadoDto;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.acuerdo.AcuerdoVersion;
import mx.com.checador.domain.acuerdo.AcuerdoVersionRepository;
import mx.com.checador.domain.acuerdo.EmpleadoAcuerdo;
import mx.com.checador.domain.acuerdo.EmpleadoAcuerdoRepository;
import mx.com.checador.domain.empleado.Empleado;
import mx.com.checador.domain.empleado.EmpleadoRepository;
import mx.com.checador.kiosco.ZonaHorariaService;
import mx.com.checador.security.CurrentUserService;
import mx.com.checador.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Versiones del acuerdo de registro (texto del abogado del cliente) y estado de firmas. */
@Service
@Transactional
@RequiredArgsConstructor
public class AcuerdoService {

    private final AcuerdoVersionRepository repository;
    private final EmpleadoAcuerdoRepository firmaRepository;
    private final EmpleadoRepository empleadoRepository;
    private final ZonaHorariaService zonas;
    private final CurrentUserService currentUser;
    private final BitacoraService bitacora;
    private final mx.com.checador.privacidad.PrivacidadService privacidad;

    @Transactional(readOnly = true)
    public List<AcuerdoDto> listar() {
        Long vigenteId = vigenteId();
        return repository.listar().stream().map(a -> dto(a, a.getAcuerdoVersionId().equals(vigenteId))).toList();
    }

    public AcuerdoDto crear(AcuerdoRequest req) {
        AcuerdoVersion a = new AcuerdoVersion();
        a.setEmpresaId(TenantContext.require());
        a.setVersion(req.version().trim());
        a.setTitulo(req.titulo().trim());
        // Si ya hay aviso de privacidad, va incluido en el acuerdo para que se firme junto.
        var aviso = privacidad.vigente();
        a.setTexto(aviso.map(v -> mx.com.checador.privacidad.PrivacidadService.conAviso(req.texto().trim(), v.version(), v.texto()))
                .orElse(req.texto().trim()));
        a.setAvisoPrivacidadId(aviso.map(v -> v.avisoPrivacidadId()).orElse(null));
        a.setVigenteDesde(req.vigenteDesde());
        a.setCreadoPor(currentUser.requerido().usuarioId());
        a = repository.saveAndFlush(a);
        AcuerdoDto dto = dto(a, a.getAcuerdoVersionId().equals(vigenteId()));
        bitacora.registrar("ALTA", "acuerdo_version", a.getAcuerdoVersionId(), null,
                Map.of("version", a.getVersion(), "vigenteDesde", a.getVigenteDesde().toString(), "textoHash", a.getTextoHash()));
        return dto;
    }

    /** Estado de firma de cada empleado activo para una versión (la vigente si no se indica). */
    @Transactional(readOnly = true)
    public List<FirmaEstadoDto> firmas(Long versionId) {
        Long id = versionId != null ? versionId : vigenteId();
        if (id == null) {
            throw BusinessException.notFound("No hay un acuerdo vigente.");
        }
        if (!repository.existsById(id)) {
            throw BusinessException.notFound("La versión del acuerdo no existe.");
        }
        Map<Long, EmpleadoAcuerdo> firmas = firmaRepository.deVersion(id).stream()
                .collect(Collectors.toMap(EmpleadoAcuerdo::getEmpleadoId, Function.identity()));
        return empleadoRepository.buscar("", 0L).stream()
                .filter(e -> Boolean.TRUE.equals(e.getActivo()))
                .map(e -> {
                    EmpleadoAcuerdo f = firmas.get(e.getEmpleadoId());
                    return new FirmaEstadoDto(e.getEmpleadoId(), e.getNumeroEmpleado(), e.getNombreCompleto(), f != null,
                            f == null ? null : f.getFirmadoEn(), f == null ? null : f.getMetodoElegido(),
                            f == null ? null : f.getConsentimientoBiometrico(), f == null ? null : f.getHashFirma());
                })
                .toList();
    }

    private Long vigenteId() {
        LocalDate hoy = LocalDate.now(zonas.deEmpresa(TenantContext.require()));
        Optional<AcuerdoVersion> v = repository.vigente(hoy);
        return v.map(AcuerdoVersion::getAcuerdoVersionId).orElse(null);
    }

    private static AcuerdoDto dto(AcuerdoVersion a, boolean vigente) {
        return new AcuerdoDto(a.getAcuerdoVersionId(), a.getVersion(), a.getTitulo(), a.getTexto(), a.getTextoHash(),
                a.getVigenteDesde(), vigente, a.getCreadoEn());
    }
}
