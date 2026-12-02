package mx.com.checador.catalogo;

import lombok.RequiredArgsConstructor;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.catalogo.dto.PuestoDto;
import mx.com.checador.catalogo.dto.PuestoRequest;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.organizacion.Puesto;
import mx.com.checador.domain.organizacion.PuestoRepository;
import mx.com.checador.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional
@RequiredArgsConstructor
public class PuestoService {

    private final PuestoRepository repository;
    private final BitacoraService bitacora;

    @Transactional(readOnly = true)
    public List<PuestoDto> listar() {
        return repository.listar().stream().map(PuestoDto::de).toList();
    }

    public PuestoDto crear(PuestoRequest req) {
        Puesto p = new Puesto();
        p.setEmpresaId(TenantContext.require());
        p.setNombre(req.nombre().trim());
        p = repository.saveAndFlush(p);
        PuestoDto dto = PuestoDto.de(p);
        bitacora.registrar("ALTA", "puesto", p.getPuestoId(), null, dto);
        return dto;
    }

    public PuestoDto actualizar(Long id, PuestoRequest req) {
        Puesto p = obtener(id);
        PuestoDto antes = PuestoDto.de(p);
        p.setNombre(req.nombre().trim());
        p = repository.saveAndFlush(p);
        PuestoDto dto = PuestoDto.de(p);
        bitacora.registrar("CAMBIO", "puesto", id, antes, dto);
        return dto;
    }

    public PuestoDto cambiarEstado(Long id, boolean activo) {
        Puesto p = obtener(id);
        PuestoDto antes = PuestoDto.de(p);
        p.setActivo(activo);
        p = repository.saveAndFlush(p);
        PuestoDto dto = PuestoDto.de(p);
        bitacora.registrar(activo ? "REACTIVACION" : "BAJA", "puesto", id, antes, dto);
        return dto;
    }

    private Puesto obtener(Long id) {
        return repository.findById(id).orElseThrow(() -> BusinessException.notFound("El puesto no existe."));
    }
}
