package mx.com.checador.incidencia;

import lombok.RequiredArgsConstructor;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.incidencia.TipoIncidencia;
import mx.com.checador.domain.incidencia.TipoIncidenciaRepository;
import mx.com.checador.incidencia.dto.TipoIncidenciaDto;
import mx.com.checador.incidencia.dto.TipoIncidenciaRequest;
import mx.com.checador.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional
@RequiredArgsConstructor
public class TipoIncidenciaService {

    private final TipoIncidenciaRepository repository;
    private final BitacoraService bitacora;

    @Transactional(readOnly = true)
    public List<TipoIncidenciaDto> listar() {
        return repository.todos().stream().map(TipoIncidenciaService::dto).toList();
    }

    public TipoIncidenciaDto crear(TipoIncidenciaRequest req) {
        TipoIncidencia t = new TipoIncidencia();
        t.setEmpresaId(TenantContext.require());
        aplicar(t, req);
        t = repository.saveAndFlush(t);
        TipoIncidenciaDto dto = dto(t);
        bitacora.registrar("ALTA", "tipo_incidencia", t.getTipoIncidenciaId(), null, dto);
        return dto;
    }

    public TipoIncidenciaDto actualizar(Long id, TipoIncidenciaRequest req) {
        TipoIncidencia t = repository.findById(id)
                .orElseThrow(() -> BusinessException.notFound("El tipo de incidencia no existe."));
        TipoIncidenciaDto antes = dto(t);
        if (TipoIncidencia.VACACIONES.equals(t.getClave()) && !TipoIncidencia.VACACIONES.equals(req.clave().trim())) {
            throw BusinessException.unprocessable("La clave VACACIONES no se puede cambiar: el saldo de vacaciones depende de ella.");
        }
        aplicar(t, req);
        t = repository.saveAndFlush(t);
        TipoIncidenciaDto dto = dto(t);
        bitacora.registrar("CAMBIO", "tipo_incidencia", id, antes, dto);
        return dto;
    }

    private static void aplicar(TipoIncidencia t, TipoIncidenciaRequest req) {
        t.setClave(req.clave().trim());
        t.setNombre(req.nombre().trim());
        t.setConGoce(req.conGoce());
        t.setDescuentaVacaciones(Boolean.TRUE.equals(req.descuentaVacaciones()));
        t.setRequiereFolio(Boolean.TRUE.equals(req.requiereFolio()));
        t.setActivo(req.activo() == null || req.activo());
    }

    static TipoIncidenciaDto dto(TipoIncidencia t) {
        return new TipoIncidenciaDto(t.getTipoIncidenciaId(), t.getClave(), t.getNombre(),
                Boolean.TRUE.equals(t.getConGoce()), Boolean.TRUE.equals(t.getDescuentaVacaciones()),
                Boolean.TRUE.equals(t.getRequiereFolio()), Boolean.TRUE.equals(t.getActivo()));
    }
}
