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

    private final mx.com.checador.fiscal.FiscalService fiscal;
    private final SucursalRepository repository;
    private final BitacoraService bitacora;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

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

    /** La checada desde celular más reciente hecha en esta sucursal (para tomar de ahí el punto de la zona). */
    @Transactional(readOnly = true)
    public java.util.Optional<mx.com.checador.catalogo.dto.UltimaUbicacionDto> ultimaUbicacion(Long id) {
        obtener(id);
        return jdbc.query("""
                SELECT u.latitud, u.longitud, u.precision_m, u.direccion, c.ts_checada,
                       concat_ws(' ', e.nombre, e.apellido_paterno) AS empleado
                FROM checada c
                JOIN checada_ubicacion u ON u.empresa_id = c.empresa_id AND u.checada_id = c.checada_id
                JOIN empleado e ON e.empresa_id = c.empresa_id AND e.empleado_id = c.empleado_id
                WHERE c.sucursal_id = ? AND coalesce(u.simulada, false) = false
                ORDER BY (u.precision_m IS NULL), c.ts_checada DESC
                LIMIT 1
                """, (rs, i) -> {
            java.math.BigDecimal p = rs.getBigDecimal("precision_m");
            return new mx.com.checador.catalogo.dto.UltimaUbicacionDto(rs.getDouble("latitud"), rs.getDouble("longitud"),
                    p == null ? null : p.doubleValue(), rs.getString("direccion"), rs.getString("empleado"),
                    rs.getTimestamp("ts_checada").toInstant());
        }, id).stream().findFirst();
    }

    private Sucursal obtener(Long id) {
        return repository.findById(id).orElseThrow(() -> BusinessException.notFound("La sucursal no existe."));
    }

    private void aplicar(Sucursal s, SucursalRequest req) {
        fiscal.validarRegistro(req.registroPatronalId());
        s.setRegistroPatronalId(req.registroPatronalId());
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
        if (req.zona() != null) {
            aplicarZona(s, req.zona());
        }
    }

    private static void aplicarZona(Sucursal s, mx.com.checador.catalogo.dto.ZonaChecadoDto z) {
        if ((z.latitud() == null) != (z.longitud() == null)) {
            throw BusinessException.badRequest("Captura latitud y longitud juntas, o deja las dos vacías.");
        }
        if (z.latitud() != null && z.latitud() == 0 && z.longitud() == 0) {
            throw BusinessException.badRequest("La ubicación 0, 0 no es válida: está en el mar.");
        }
        if (!"APAGADA".equals(z.modo()) && z.latitud() == null) {
            throw BusinessException.badRequest("Para revisar la zona, primero indica dónde está la sucursal.");
        }
        s.setLatitud(z.latitud() == null ? null
                : java.math.BigDecimal.valueOf(z.latitud()).setScale(6, java.math.RoundingMode.HALF_UP));
        s.setLongitud(z.longitud() == null ? null
                : java.math.BigDecimal.valueOf(z.longitud()).setScale(6, java.math.RoundingMode.HALF_UP));
        s.setZonaRadioM(z.radioM());
        s.setZonaModo(z.modo());
    }

    static String blancoANull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
