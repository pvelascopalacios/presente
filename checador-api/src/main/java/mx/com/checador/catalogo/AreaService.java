package mx.com.checador.catalogo;

import lombok.RequiredArgsConstructor;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.catalogo.dto.AreaDto;
import mx.com.checador.catalogo.dto.AreaRequest;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.empleado.EmpleadoRepository;
import mx.com.checador.domain.organizacion.Area;
import mx.com.checador.domain.organizacion.AreaRepository;
import mx.com.checador.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional
@RequiredArgsConstructor
public class AreaService {

    private final AreaRepository repository;
    private final EmpleadoRepository empleadoRepository;
    private final BitacoraService bitacora;

    @Transactional(readOnly = true)
    public List<AreaDto> listar() {
        return repository.listar().stream().map(AreaDto::de).toList();
    }

    public AreaDto crear(AreaRequest req) {
        Area a = new Area();
        a.setEmpresaId(TenantContext.require());
        aplicar(a, req);
        a = repository.saveAndFlush(a);
        AreaDto dto = AreaDto.de(a);
        bitacora.registrar("ALTA", "area", a.getAreaId(), null, dto);
        return dto;
    }

    public AreaDto actualizar(Long id, AreaRequest req) {
        Area a = obtener(id);
        AreaDto antes = AreaDto.de(a);
        aplicar(a, req);
        a = repository.saveAndFlush(a);
        AreaDto dto = AreaDto.de(a);
        bitacora.registrar("CAMBIO", "area", id, antes, dto);
        return dto;
    }

    public AreaDto cambiarEstado(Long id, boolean activo) {
        Area a = obtener(id);
        AreaDto antes = AreaDto.de(a);
        a.setActivo(activo);
        a = repository.saveAndFlush(a);
        AreaDto dto = AreaDto.de(a);
        bitacora.registrar(activo ? "REACTIVACION" : "BAJA", "area", id, antes, dto);
        return dto;
    }

    private Area obtener(Long id) {
        return repository.findById(id).orElseThrow(() -> BusinessException.notFound("El área no existe."));
    }

    private void aplicar(Area a, AreaRequest req) {
        a.setNombre(req.nombre().trim());
        if (req.jefeEmpleadoId() != null && !empleadoRepository.existsById(req.jefeEmpleadoId())) {
            throw BusinessException.badRequest("El jefe de área indicado no existe.");
        }
        a.setJefeEmpleadoId(req.jefeEmpleadoId());
    }
}
