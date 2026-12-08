package mx.com.checador.primerospasos;

import lombok.RequiredArgsConstructor;
import mx.com.checador.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Qué le falta a la empresa para empezar a checar. Cada paso se da por hecho con lo que ya hay en la base:
 * si una empresa ya tiene turnos, ese paso aparece completo aunque nunca haya abierto la guía.
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class PrimerosPasosService {

    private final JdbcTemplate jdbc;

    public PrimerosPasosDto estado() {
        long e = TenantContext.require();
        PrimerosPasosDto dto = jdbc.queryForObject("""
                SELECT
                  (SELECT CASE WHEN coalesce(rfc, '') <> '' THEN 1 ELSE 0 END FROM empresa WHERE empresa_id = ?) AS empresa,
                  (SELECT count(*) FROM sucursal WHERE empresa_id = ? AND activo AND coalesce(trim(direccion), '') <> '') AS sucursales,
                  (SELECT count(*) FROM turno WHERE empresa_id = ? AND activo) AS turnos,
                  (SELECT count(*) FROM empleado WHERE empresa_id = ? AND activo) AS empleados,
                  (SELECT count(*) FROM dispositivo WHERE empresa_id = ? AND activo AND vinculado_en IS NOT NULL) AS equipos,
                  (SELECT count(*) FROM acuerdo_version WHERE empresa_id = ?) AS acuerdos,
                  (SELECT count(*) FROM aviso_privacidad WHERE empresa_id = ?)
                    + (SELECT CASE WHEN coalesce(aviso_privacidad_url, '') <> '' THEN 1 ELSE 0 END FROM empresa WHERE empresa_id = ?) AS avisos
                """, (rs, i) -> {
            long acuerdos = rs.getLong("acuerdos");
            long avisos = rs.getLong("avisos");
            List<PrimerosPasosDto.Paso> pasos = List.of(
                    paso("EMPRESA", rs.getLong("empresa")),
                    paso("SUCURSAL", rs.getLong("sucursales")),
                    paso("TURNO", rs.getLong("turnos")),
                    paso("EMPLEADOS", rs.getLong("empleados")),
                    paso("EQUIPO", rs.getLong("equipos")),
                    // el acuerdo de registro y el aviso de privacidad van juntos: los dos se necesitan para checar
                    new PrimerosPasosDto.Paso("ACUERDO", acuerdos > 0 && avisos > 0, (acuerdos > 0 ? 1 : 0) + (avisos > 0 ? 1 : 0)));
            int completos = (int) pasos.stream().filter(PrimerosPasosDto.Paso::completo).count();
            return new PrimerosPasosDto(completos, pasos.size(), pasos);
        }, e, e, e, e, e, e, e, e);
        return dto;
    }

    private static PrimerosPasosDto.Paso paso(String clave, long cantidad) {
        return new PrimerosPasosDto.Paso(clave, cantidad > 0, cantidad);
    }
}
