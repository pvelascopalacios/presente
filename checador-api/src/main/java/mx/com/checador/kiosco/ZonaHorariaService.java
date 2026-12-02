package mx.com.checador.kiosco;

import lombok.RequiredArgsConstructor;
import mx.com.checador.domain.organizacion.EmpresaRepository;
import mx.com.checador.domain.organizacion.SucursalRepository;
import org.springframework.stereotype.Component;

import java.time.ZoneId;

/** Zona horaria de una sucursal; si no tiene, la de su empresa. Debe llamarse dentro de una transacción. */
@Component
@RequiredArgsConstructor
public class ZonaHorariaService {

    private static final ZoneId DEFAULT = ZoneId.of("America/Mexico_City");

    private final SucursalRepository sucursalRepository;
    private final EmpresaRepository empresaRepository;

    public ZoneId deSucursal(Long sucursalId) {
        return sucursalRepository.findById(sucursalId)
                .map(s -> s.getZonaHoraria() != null ? ZoneId.of(s.getZonaHoraria()) : deEmpresa(s.getEmpresaId()))
                .orElse(DEFAULT);
    }

    public ZoneId deEmpresa(Long empresaId) {
        return empresaRepository.findById(empresaId).map(e -> ZoneId.of(e.getZonaHoraria())).orElse(DEFAULT);
    }
}
