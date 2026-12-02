package mx.com.checador.catalogo;

import lombok.RequiredArgsConstructor;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.catalogo.dto.SucursalDto;
import mx.com.checador.catalogo.dto.SucursalRequest;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.organizacion.Sucursal;
import mx.com.checador.domain.organizacion.SucursalRepository;
import mx.com.checador.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.List;

@Service
@Transactional
@RequiredArgsConstructor
public class SucursalService {

    private final SucursalRepository repository;
    private final BitacoraService bitacora;

    @Transactional(readOnly = true)
    public List<SucursalDto> listar() {
        return repository.listar().stream().map(SucursalDto::de).toList();
    }

    public SucursalDto crear(SucursalRequest req) {
        Sucursal s = new Sucursal();
        s.setEmpresaId(TenantContext.require());
        aplicar(s, req);
        s = repository.saveAndFlush(s);
        SucursalDto dto = SucursalDto.de(s);
        bitacora.registrar("ALTA", "sucursal", s.getSucursalId(), null, dto);
        return dto;
    }

    public SucursalDto actualizar(Long id, SucursalRequest req) {
        Sucursal s = obtener(id);
        SucursalDto antes = SucursalDto.de(s);
        aplicar(s, req);
        s = repository.saveAndFlush(s);
        SucursalDto dto = SucursalDto.de(s);
        bitacora.registrar("CAMBIO", "sucursal", id, antes, dto);
        return dto;
    }

    public SucursalDto cambiarEstado(Long id, boolean activo) {
        Sucursal s = obtener(id);
        SucursalDto antes = SucursalDto.de(s);
        s.setActivo(activo);
        s = repository.saveAndFlush(s);
        SucursalDto dto = SucursalDto.de(s);
        bitacora.registrar(activo ? "REACTIVACION" : "BAJA", "sucursal", id, antes, dto);
        return dto;
    }

    private Sucursal obtener(Long id) {
        return repository.findById(id).orElseThrow(() -> BusinessException.notFound("La sucursal no existe."));
    }

    private static void aplicar(Sucursal s, SucursalRequest req) {
        s.setNombre(req.nombre().trim());
        s.setDireccion(blancoANull(req.direccion()));
        String zona = blancoANull(req.zonaHoraria());
        if (zona != null) {
            try {
                ZoneId.of(zona);
            } catch (DateTimeException e) {
                throw BusinessException.badRequest("La zona horaria no es válida (ej.: America/Mexico_City).");
            }
        }
        s.setZonaHoraria(zona);
    }

    static String blancoANull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
