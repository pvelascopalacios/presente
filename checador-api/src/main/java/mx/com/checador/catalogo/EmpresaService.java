package mx.com.checador.catalogo;

import lombok.RequiredArgsConstructor;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.catalogo.dto.EmpresaDto;
import mx.com.checador.catalogo.dto.EmpresaRequest;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.organizacion.Empresa;
import mx.com.checador.domain.organizacion.EmpresaRepository;
import mx.com.checador.security.CurrentUserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;

import static mx.com.checador.catalogo.SucursalService.blancoANull;

/** Datos de la empresa de la sesión. */
@Service
@RequiredArgsConstructor
public class EmpresaService {

    private final EmpresaRepository repository;
    private final CurrentUserService currentUser;
    private final BitacoraService bitacora;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public EmpresaDto actual() {
        return dto(cargar());
    }

    @Transactional
    public EmpresaDto actualizar(EmpresaRequest req) {
        Empresa e = cargar();
        Map<String, Object> antes = resumen(e);

        String zona = req.zonaHoraria().trim();
        try {
            ZoneId.of(zona);
        } catch (DateTimeException ex) {
            throw BusinessException.badRequest("La zona horaria no es válida (ej.: America/Mexico_City).");
        }
        e.setRazonSocial(req.razonSocial().trim());
        e.setNombreComercial(blancoANull(req.nombreComercial()));
        String rfc = blancoANull(req.rfc());
        e.setRfc(rfc == null ? null : rfc.toUpperCase());
        e.setZonaHoraria(zona);
        e.setAvisoPrivacidadUrl(blancoANull(req.avisoPrivacidadUrl()));
        repository.saveAndFlush(e);
        // La razón social principal es la de la empresa: se mantienen iguales.
        jdbc.update("UPDATE razon_social SET nombre = ?, rfc = ? WHERE empresa_id = ? AND principal",
                e.getRazonSocial(), e.getRfc(), e.getEmpresaId());

        bitacora.registrar("EMPRESA_CAMBIO", "empresa", e.getEmpresaId(), antes, resumen(e));
        return dto(e);
    }

    private Empresa cargar() {
        return repository.findById(currentUser.requerido().empresaId())
                .orElseThrow(() -> BusinessException.notFound("La empresa no existe."));
    }

    private static EmpresaDto dto(Empresa e) {
        return new EmpresaDto(e.getEmpresaId(), e.getClave(), e.getRazonSocial(), e.getNombreComercial(), e.getRfc(),
                e.getZonaHoraria(), e.getAvisoPrivacidadUrl(), e.getActualizadoEn());
    }

    private static Map<String, Object> resumen(Empresa e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("razonSocial", e.getRazonSocial());
        m.put("nombreComercial", e.getNombreComercial());
        m.put("rfc", e.getRfc());
        m.put("zonaHoraria", e.getZonaHoraria());
        m.put("avisoPrivacidadUrl", e.getAvisoPrivacidadUrl());
        return m;
    }
}
