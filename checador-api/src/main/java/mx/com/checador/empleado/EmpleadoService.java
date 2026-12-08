package mx.com.checador.empleado;

import mx.com.checador.fiscal.FiscalDtos;
import mx.com.checador.fiscal.FiscalService;
import lombok.RequiredArgsConstructor;
import mx.com.checador.security.AlcanceService;
import mx.com.checador.biometria.RostroService;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.empleado.Empleado;
import mx.com.checador.domain.empleado.EmpleadoRepository;
import mx.com.checador.domain.empleado.MetodoChecada;
import mx.com.checador.domain.organizacion.*;
import mx.com.checador.empleado.dto.*;
import mx.com.checador.storage.FotoStorage;
import org.springframework.jdbc.core.JdbcTemplate;
import mx.com.checador.tenant.TenantContext;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
@Transactional
@RequiredArgsConstructor
public class EmpleadoService {

    private final FiscalService fiscal;
    private final AlcanceService alcance;
    private final EmpleadoRepository repository;
    private final SucursalRepository sucursalRepository;
    private final AreaRepository areaRepository;
    private final PuestoRepository puestoRepository;
    private final PasswordEncoder passwordEncoder;
    private final BitacoraService bitacora;
    private final RostroService rostroService;
    private final FotoStorage fotoStorage;
    private final JdbcTemplate jdbcTemplate;

    @Transactional(readOnly = true)
    public List<EmpleadoDto> buscar(String q, Long sucursalId, Boolean activo) {
        String filtro = q == null ? "" : q.trim();
        List<Empleado> empleados = alcance.filtrar(repository.buscar(filtro, sucursalId == null ? 0L : sucursalId).stream()
                .filter(e -> activo == null || activo.equals(e.getActivo()))
                .toList(), Empleado::getEmpleadoId);
        Nombres n = nombres();
        return empleados.stream().map(e -> dto(e, n)).toList();
    }

    @Transactional(readOnly = true)
    public EmpleadoDto obtenerDto(Long id) {
        return dto(obtener(id), nombres());
    }

    public EmpleadoDto crear(EmpleadoAltaRequest req) {
        validarSucursalPropia(req.empleado().sucursalId());
        Empleado e = new Empleado();
        e.setEmpresaId(TenantContext.require());
        aplicar(e, req.empleado());
        e.setPinHash(passwordEncoder.encode(req.pin()));
        e = repository.saveAndFlush(e);
        EmpleadoDto dto = dto(e, nombres());
        bitacora.registrar("ALTA", "empleado", e.getEmpleadoId(), null, dto);
        return dto;
    }

    public EmpleadoDto actualizar(Long id, EmpleadoRequest req) {
        Empleado e = obtener(id);
        if (!req.sucursalId().equals(e.getSucursalId())) {
            validarSucursalPropia(req.sucursalId());
        }
        EmpleadoDto antes = dto(e, nombres());
        aplicar(e, req);
        repository.saveAndFlush(e);
        EmpleadoDto dto = obtenerDto(id);
        bitacora.registrar("CAMBIO", "empleado", id, antes, dto);
        return dto;
    }

    public EmpleadoDto darDeBaja(Long id, BajaRequest req) {
        Empleado e = obtener(id);
        if (!Boolean.TRUE.equals(e.getActivo())) {
            throw BusinessException.conflict("El empleado ya está dado de baja.");
        }
        if (req.fechaBaja().isBefore(e.getFechaIngreso())) {
            throw BusinessException.badRequest("La fecha de baja no puede ser anterior a la de ingreso.");
        }
        EmpleadoDto antes = dto(e, nombres());
        e.setActivo(false);
        e.setFechaBaja(req.fechaBaja());
        repository.saveAndFlush(e);
        // La finalidad del rostro terminó: se borran sus plantillas al momento (LFPDPPP). Las checadas se conservan.
        rostroService.borrar(id, "Baja del empleado");
        EmpleadoDto dto = obtenerDto(id);
        bitacora.registrar("BAJA", "empleado", id, antes, Map.of("empleado", dto, "motivo", Objects.toString(req.motivo(), "")));
        return dto;
    }

    /**
     * Un año después de la baja (art. 804 LFT), borra las fotos de evidencia de sus checadas.
     * Las checadas no se tocan: siguen en el registro con su folio y su huella.
     */
    public EmpleadoDto depurarFotos(Long id) {
        Empleado e = obtener(id);
        if (!puedeDepurar(e)) {
            throw BusinessException.unprocessable(e.getFechaBaja() == null
                    ? "Solo se depuran las fotos de empleados dados de baja."
                    : "Las fotos se conservan hasta el " + conservarHasta(e) + " (art. 804 LFT).");
        }
        Instant ahora = Instant.now();
        List<String> llaves = jdbcTemplate.queryForList("""
                SELECT foto_s3_key FROM checada WHERE empleado_id = ? AND foto_s3_key IS NOT NULL
                UNION
                SELECT foto_s3_key FROM checada_rechazada WHERE empleado_id = ? AND foto_s3_key IS NOT NULL
                UNION
                SELECT foto_credencial_key FROM empleado WHERE empleado_id = ? AND foto_credencial_key IS NOT NULL
                """, String.class, id, id, id);
        fotoStorage.borrar(llaves);
        jdbcTemplate.update("UPDATE empleado SET foto_credencial_key = NULL WHERE empleado_id = ?", id);
        e.setFotosDepuradasEn(ahora);
        repository.saveAndFlush(e);
        bitacora.registrar("FOTOS_DEPURADAS", "empleado", id, null, Map.of("fotos", llaves.size()));
        return obtenerDto(id);
    }

    public EmpleadoDto reactivar(Long id) {
        Empleado e = obtener(id);
        if (Boolean.TRUE.equals(e.getActivo())) {
            throw BusinessException.conflict("El empleado ya está activo.");
        }
        EmpleadoDto antes = dto(e, nombres());
        e.setActivo(true);
        e.setFechaBaja(null);
        repository.saveAndFlush(e);
        EmpleadoDto dto = obtenerDto(id);
        bitacora.registrar("REACTIVACION", "empleado", id, antes, dto);
        return dto;
    }

    public void cambiarPin(Long id, String pin) {
        Empleado e = obtener(id);
        e.setPinHash(passwordEncoder.encode(pin));
        repository.saveAndFlush(e);
        bitacora.registrar("CAMBIO_PIN", "empleado", id, null, null); // nunca se guarda el PIN
    }

    private Empleado obtener(Long id) {
        Empleado e = repository.findById(id).orElseThrow(() -> BusinessException.notFound("El empleado no existe."));
        alcance.exigir(e.getEmpleadoId());
        return e;
    }

    /** Quien no ve a toda la empresa solo da de alta (o pasa) personas a sus sucursales. */
    private void validarSucursalPropia(Long sucursalId) {
        alcance.sucursalesParaAlta().ifPresent(lista -> {
            if (lista.isEmpty()) {
                throw BusinessException.forbidden(
                        "Para dar de alta personas necesitas ver toda la empresa o sucursales completas. Pídeselo a RH.");
            }
            if (!lista.contains(sucursalId)) {
                throw BusinessException.forbidden("Esa sucursal no es de las que tienes a tu cargo.");
            }
        });
    }

    private void aplicar(Empleado e, EmpleadoRequest r) {
        if (!sucursalRepository.existsById(r.sucursalId())) {
            throw BusinessException.badRequest("La sucursal no existe.");
        }
        if (r.areaId() != null && !areaRepository.existsById(r.areaId())) {
            throw BusinessException.badRequest("El área no existe.");
        }
        if (r.puestoId() != null && !puestoRepository.existsById(r.puestoId())) {
            throw BusinessException.badRequest("El puesto no existe.");
        }
        if (r.jefeId() != null) {
            if (r.jefeId().equals(e.getEmpleadoId())) {
                throw BusinessException.badRequest("Un empleado no puede ser su propio jefe.");
            }
            if (!repository.existsById(r.jefeId())) {
                throw BusinessException.badRequest("El jefe indicado no existe.");
            }
        }
        e.setNumeroEmpleado(r.numeroEmpleado().trim());
        e.setNombre(r.nombre().trim());
        e.setApellidoPaterno(r.apellidoPaterno().trim());
        e.setApellidoMaterno(blancoANull(r.apellidoMaterno()));
        e.setCorreo(blancoANull(r.correo()) == null ? null : r.correo().trim().toLowerCase());
        e.setTelefono(blancoANull(r.telefono()));
        e.setFechaIngreso(r.fechaIngreso());
        e.setSucursalId(r.sucursalId());
        e.setAreaId(r.areaId());
        e.setPuestoId(r.puestoId());
        e.setJefeId(r.jefeId());
        e.setMetodoChecada(r.metodoChecada() == null ? MetodoChecada.FACIAL : r.metodoChecada());
        fiscal.validarRegistro(r.registroPatronalId());
        e.setRegistroPatronalId(r.registroPatronalId());
        e.setNss(FiscalService.nss(r.nss()));
        e.setCurp(FiscalService.curp(r.curp()));
        e.setRfc(FiscalService.rfcPersona(r.rfc()));
    }

    // --- nombres de catálogos para el DTO (pocos registros por empresa) ---

    private record Nombres(Map<Long, String> sucursales, Map<Long, String> areas, Map<Long, String> puestos,
                           Map<Long, String> empleados, Map<Long, FiscalDtos.DatosFiscales> fiscales) {
    }

    private Nombres nombres() {
        return new Nombres(
                sucursalRepository.findAll().stream().collect(Collectors.toMap(Sucursal::getSucursalId, Sucursal::getNombre)),
                areaRepository.findAll().stream().collect(Collectors.toMap(Area::getAreaId, Area::getNombre)),
                puestoRepository.findAll().stream().collect(Collectors.toMap(Puesto::getPuestoId, Puesto::getNombre)),
                repository.findAll().stream().collect(Collectors.toMap(Empleado::getEmpleadoId, Empleado::getNombreCompleto)),
                fiscal.todos());
    }

    private static EmpleadoDto dto(Empleado e, Nombres n) {
        return new EmpleadoDto(
                e.getEmpleadoId(), e.getNumeroEmpleado(), e.getNombre(), e.getApellidoPaterno(), e.getApellidoMaterno(),
                e.getNombreCompleto(), e.getCorreo(), e.getTelefono(), e.getFechaIngreso(), e.getFechaBaja(),
                e.getSucursalId(), n.sucursales().get(e.getSucursalId()),
                e.getAreaId(), e.getAreaId() == null ? null : n.areas().get(e.getAreaId()),
                e.getPuestoId(), e.getPuestoId() == null ? null : n.puestos().get(e.getPuestoId()),
                e.getJefeId(), e.getJefeId() == null ? null : n.empleados().get(e.getJefeId()),
                e.getMetodoChecada(), e.getPinHash() != null, e.getActivo(),
                conservarHasta(e), puedeDepurar(e), e.getFotosDepuradasEn(),
                e.getRegistroPatronalId(), f(n, e).registroPatronal(), f(n, e).razonSocial(), f(n, e).rfcPatron(),
                e.getNss(), e.getCurp(), e.getRfc());
    }

    private static FiscalDtos.DatosFiscales f(Nombres n, Empleado e) {
        return n.fiscales().getOrDefault(e.getEmpleadoId(), FiscalDtos.DatosFiscales.VACIO);
    }

    /** Art. 804 LFT: los controles de asistencia se conservan hasta un año después de la baja. */
    private static LocalDate conservarHasta(Empleado e) {
        return e.getFechaBaja() == null ? null : e.getFechaBaja().plusYears(1);
    }

    private static boolean puedeDepurar(Empleado e) {
        return !Boolean.TRUE.equals(e.getActivo()) && e.getFechaBaja() != null && e.getFotosDepuradasEn() == null
                && LocalDate.now(ZoneId.of("America/Mexico_City")).isAfter(conservarHasta(e));
    }

    private static String blancoANull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
