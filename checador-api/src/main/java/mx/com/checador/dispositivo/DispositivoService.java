package mx.com.checador.dispositivo;

import lombok.RequiredArgsConstructor;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.common.Hashes;
import mx.com.checador.dispositivo.dto.CodigoVinculacionDto;
import mx.com.checador.dispositivo.dto.DispositivoDto;
import mx.com.checador.dispositivo.dto.DispositivoRequest;
import mx.com.checador.domain.dispositivo.Dispositivo;
import mx.com.checador.domain.dispositivo.DispositivoRepository;
import mx.com.checador.domain.organizacion.Sucursal;
import mx.com.checador.domain.organizacion.SucursalRepository;
import mx.com.checador.tenant.TenantContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Transactional
@RequiredArgsConstructor
public class DispositivoService {

    private final DispositivoRepository repository;
    private final SucursalRepository sucursalRepository;
    private final BitacoraService bitacora;

    @Value("${checador.kiosco.vinculacion-minutos:30}")
    private int vinculacionMinutos;

    @Transactional(readOnly = true)
    public List<DispositivoDto> listar() {
        Map<Long, String> sucursales = sucursalRepository.findAll().stream()
                .collect(Collectors.toMap(Sucursal::getSucursalId, Sucursal::getNombre));
        return repository.listar().stream().map(d -> dto(d, sucursales.get(d.getSucursalId()))).toList();
    }

    public CodigoVinculacionDto crear(DispositivoRequest req) {
        Sucursal s = sucursal(req.sucursalId());
        Dispositivo d = new Dispositivo();
        d.setEmpresaId(TenantContext.require());
        d.setSucursalId(s.getSucursalId());
        d.setCodigo(req.codigo().trim());
        d.setNombre(blancoANull(req.nombre()));
        d.setTipo(req.tipo() == null ? "TABLET" : req.tipo());
        d.setPropiedad("RENTA"); // la consola lo cambia si el cliente compró el equipo
        String codigo = asignarCodigo(d);
        d = repository.saveAndFlush(d);
        DispositivoDto dto = dto(d, s.getNombre());
        bitacora.registrar("ALTA", "dispositivo", d.getDispositivoId(), null, dto);
        return new CodigoVinculacionDto(dto, codigo, d.getCodigoVinculacionExpira());
    }

    /** Desvincula la tablet actual (su token deja de servir) y genera un código nuevo. */
    public CodigoVinculacionDto nuevoCodigo(Long id) {
        Dispositivo d = obtener(id);
        if (!Boolean.TRUE.equals(d.getActivo())) {
            throw BusinessException.unprocessable("El dispositivo está desactivado.");
        }
        boolean estabaVinculado = d.getTokenHash() != null;
        d.setTokenHash(null);
        d.setVinculadoEn(null);
        String codigo = asignarCodigo(d);
        d = repository.saveAndFlush(d);
        DispositivoDto dto = dto(d, sucursal(d.getSucursalId()).getNombre());
        bitacora.registrar("NUEVO_CODIGO", "dispositivo", id, Map.of("vinculado", estabaVinculado), Map.of("vinculado", false));
        return new CodigoVinculacionDto(dto, codigo, d.getCodigoVinculacionExpira());
    }

    public DispositivoDto cambiarEstado(Long id, boolean activo) {
        Dispositivo d = obtener(id);
        DispositivoDto antes = dto(d, sucursal(d.getSucursalId()).getNombre());
        d.setActivo(activo);
        if (!activo) {
            d.setTokenHash(null);
            d.setCodigoVinculacionHash(null);
            d.setCodigoVinculacionExpira(null);
        }
        d = repository.saveAndFlush(d);
        DispositivoDto dto = dto(d, antes.sucursal());
        bitacora.registrar(activo ? "REACTIVACION" : "BAJA", "dispositivo", id, antes, dto);
        return dto;
    }

    private String asignarCodigo(Dispositivo d) {
        String codigo = Hashes.codigoVinculacion();
        d.setCodigoVinculacionHash(Hashes.sha256Hex(Hashes.normalizarCodigo(codigo)));
        d.setCodigoVinculacionExpira(Instant.now().plus(vinculacionMinutos, ChronoUnit.MINUTES));
        return codigo;
    }

    private Dispositivo obtener(Long id) {
        // Los celulares personales se administran desde la ficha del empleado, no desde Tablets.
        return repository.findById(id).filter(d -> !"PERSONAL".equals(d.getTipo()))
                .orElseThrow(() -> BusinessException.notFound("El dispositivo no existe."));
    }

    private Sucursal sucursal(Long id) {
        return sucursalRepository.findById(id).orElseThrow(() -> BusinessException.badRequest("La sucursal no existe."));
    }

    private static DispositivoDto dto(Dispositivo d, String sucursal) {
        boolean enLinea = d.getUltimaConexion() != null
                && Duration.between(d.getUltimaConexion(), Instant.now()).toMinutes() < 5;
        return new DispositivoDto(d.getDispositivoId(), d.getCodigo(), d.getNombre(), d.getSucursalId(), sucursal,
                d.getTokenHash() != null, d.getVinculadoEn(), enLinea, d.getUltimaConexion(), d.getVersionApp(),
                d.getBateria(), d.getPendientesCola(), d.getActivo(), d.getTipo(), d.getPropiedad());
    }

    private static String blancoANull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
