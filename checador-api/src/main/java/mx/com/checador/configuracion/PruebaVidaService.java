package mx.com.checador.configuracion;

import lombok.RequiredArgsConstructor;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.configuracion.PruebaVidaController.PruebaVidaDto;
import mx.com.checador.configuracion.PruebaVidaController.SucursalModo;
import mx.com.checador.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@Transactional
@RequiredArgsConstructor
public class PruebaVidaService {

    private final JdbcTemplate jdbc;
    private final BitacoraService bitacora;

    @Transactional(readOnly = true)
    public PruebaVidaDto ver() {
        String modo = jdbc.queryForObject("SELECT prueba_vida FROM empresa WHERE empresa_id = ?", String.class,
                TenantContext.require());
        List<SucursalModo> sucursales = jdbc.query("""
                SELECT sucursal_id, nombre, prueba_vida FROM sucursal WHERE activo ORDER BY lower(nombre)
                """, (rs, i) -> new SucursalModo(rs.getLong("sucursal_id"), rs.getString("nombre"),
                rs.getString("prueba_vida")));
        return new PruebaVidaDto(modo, sucursales);
    }

    public PruebaVidaDto empresa(String modo) {
        String antes = ver().modo();
        jdbc.update("UPDATE empresa SET prueba_vida = ? WHERE empresa_id = ?", modo, TenantContext.require());
        bitacora.registrar("PRUEBA_VIDA_EMPRESA", "empresa", TenantContext.require(), Map.of("modo", antes),
                Map.of("modo", modo));
        return ver();
    }

    public PruebaVidaDto sucursal(Long sucursalId, String modo) {
        List<String> antes = jdbc.queryForList("SELECT coalesce(prueba_vida, 'EMPRESA') FROM sucursal WHERE sucursal_id = ?",
                String.class, sucursalId);
        if (antes.isEmpty()) {
            throw BusinessException.notFound("La sucursal no existe.");
        }
        jdbc.update("UPDATE sucursal SET prueba_vida = ? WHERE sucursal_id = ?", modo, sucursalId);
        Map<String, Object> despues = new HashMap<>();
        despues.put("modo", modo == null ? "EMPRESA" : modo);
        bitacora.registrar("PRUEBA_VIDA_SUCURSAL", "sucursal", sucursalId, Map.of("modo", antes.get(0)), despues);
        return ver();
    }
}
