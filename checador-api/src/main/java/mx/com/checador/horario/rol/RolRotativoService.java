package mx.com.checador.horario.rol;

import lombok.RequiredArgsConstructor;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.horario.Turno;
import mx.com.checador.domain.horario.TurnoRepository;
import mx.com.checador.horario.TurnoDelDiaService;
import mx.com.checador.horario.rol.RolRotativoDtos.CalendarioDto;
import mx.com.checador.horario.rol.RolRotativoDtos.CeldaDto;
import mx.com.checador.horario.rol.RolRotativoDtos.FilaCalendarioDto;
import mx.com.checador.horario.rol.RolRotativoDtos.GrupoDto;
import mx.com.checador.horario.rol.RolRotativoDtos.GrupoRequest;
import mx.com.checador.horario.rol.RolRotativoDtos.PasoDto;
import mx.com.checador.horario.rol.RolRotativoDtos.RolDto;
import mx.com.checador.horario.rol.RolRotativoDtos.RolRequest;
import mx.com.checador.horario.rol.RolRotativoRepository.Grupo;
import mx.com.checador.horario.rol.RolRotativoRepository.Paso;
import mx.com.checador.horario.rol.RolRotativoRepository.Rol;
import mx.com.checador.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Roles rotativos: un ciclo de turnos que se repite (por días o por semanas) y grupos desfasados.
 * Cambiar un rol afecta los días que se calculen después; los ya cerrados no cambian salvo que se recalculen.
 */
@Service
@Transactional
@RequiredArgsConstructor
public class RolRotativoService {

    private static final ZoneId MX = ZoneId.of("America/Mexico_City");
    private static final DateTimeFormatter HH = DateTimeFormatter.ofPattern("HH:mm");
    private static final int MAX_DIAS_CALENDARIO = 42;

    private final RolRotativoRepository repo;
    private final TurnoRepository turnos;
    private final TurnoDelDiaService turnoDelDia;
    private final BitacoraService bitacora;

    @Transactional(readOnly = true)
    public List<RolDto> listar() {
        Map<Long, Turno> t = turnosPorId();
        return repo.roles().stream().map(r -> dto(r, t)).toList();
    }

    @Transactional(readOnly = true)
    public RolDto obtener(Long id) {
        return dto(rol(id), turnosPorId());
    }

    public RolDto crear(RolRequest req) {
        String nombre = req.nombre().trim();
        validar(req, null);
        Long empresaId = TenantContext.require();
        Long id = repo.crearRol(empresaId, nombre, req.tipo());
        repo.reemplazarPasos(empresaId, id, req.pasos());
        for (GrupoRequest g : req.grupos()) {
            repo.crearGrupo(empresaId, id, g.nombre().trim(), inicio(req.tipo(), g.fechaInicio()));
        }
        RolDto dto = obtener(id);
        bitacora.registrar("ALTA", "rol_rotativo", id, null, dto);
        return dto;
    }

    public RolDto actualizar(Long id, RolRequest req) {
        RolDto antes = obtener(id);
        validar(req, id);
        Long empresaId = TenantContext.require();
        repo.actualizarRol(id, req.nombre().trim(), req.tipo());
        repo.reemplazarPasos(empresaId, id, req.pasos());
        Set<Long> existentes = repo.grupos(id).stream().map(Grupo::grupoId).collect(Collectors.toSet());
        for (GrupoRequest g : req.grupos()) {
            LocalDate ini = inicio(req.tipo(), g.fechaInicio());
            if (g.grupoId() == null) {
                repo.crearGrupo(empresaId, id, g.nombre().trim(), ini);
            } else if (existentes.contains(g.grupoId())) {
                repo.actualizarGrupo(g.grupoId(), g.nombre().trim(), ini, g.activo() == null || g.activo());
            } else {
                throw BusinessException.badRequest("Un grupo no es de este rol.");
            }
        }
        RolDto dto = obtener(id);
        bitacora.registrar("CAMBIO", "rol_rotativo", id, antes, dto);
        return dto;
    }

    public RolDto cambiarEstado(Long id, boolean activo) {
        RolDto r = obtener(id);
        if (!activo && r.personas() > 0) {
            throw BusinessException.unprocessable("Hay " + r.personas() + " personas en este rol. Pásalas a otro turno o rol primero.");
        }
        repo.cambiarEstado(id, activo);
        bitacora.registrar(activo ? "REACTIVADO" : "DESACTIVADO", "rol_rotativo", id, null, Map.of("nombre", r.nombre()));
        return obtener(id);
    }

    /** Qué le toca a cada grupo activo del rol desde una fecha (máximo 6 semanas). */
    @Transactional(readOnly = true)
    public CalendarioDto calendario(Long id, LocalDate desde, int dias) {
        rol(id);
        int n = Math.max(1, Math.min(dias, MAX_DIAS_CALENDARIO));
        LocalDate hasta = desde.plusDays(n - 1L);
        List<FilaCalendarioDto> filas = new ArrayList<>();
        for (Grupo g : repo.grupos(id)) {
            if (!g.activo()) {
                continue;
            }
            List<CeldaDto> celdas = new ArrayList<>();
            for (LocalDate f = desde; !f.isAfter(hasta); f = f.plusDays(1)) {
                LocalDate fecha = f;
                celdas.add(turnoDelDia.delGrupo(g.grupoId(), f)
                        .map(td -> new CeldaDto(fecha, td.descanso() ? null : td.turno().getTurnoId(),
                                td.descanso() ? null : td.turno().getNombre(),
                                td.descanso() ? null : horario(td.turno()), td.descanso()))
                        .orElse(new CeldaDto(fecha, null, null, null, true)));
            }
            filas.add(new FilaCalendarioDto(g.grupoId(), g.nombre(), celdas));
        }
        return new CalendarioDto(desde, hasta, filas);
    }

    // ------------------------------------------------------------------

    private Rol rol(Long id) {
        return repo.rol(id).orElseThrow(() -> BusinessException.notFound("El rol no existe."));
    }

    private void validar(RolRequest req, Long id) {
        String nombre = req.nombre().trim().toLowerCase(Locale.ROOT);
        boolean repetido = repo.roles().stream()
                .anyMatch(r -> !Objects.equals(r.rolId(), id) && r.nombre().trim().toLowerCase(Locale.ROOT).equals(nombre));
        if (repetido) {
            throw BusinessException.conflict("Ya hay un rol con ese nombre.");
        }
        Map<Long, Turno> t = turnosPorId();
        boolean alguno = false;
        for (Long turnoId : req.pasos()) {
            if (turnoId == null) {
                continue;
            }
            Turno x = t.get(turnoId);
            if (x == null || !Boolean.TRUE.equals(x.getActivo())) {
                throw BusinessException.badRequest("Un turno del ciclo no existe o está inactivo.");
            }
            alguno = true;
        }
        if (!alguno) {
            throw BusinessException.badRequest("El ciclo necesita al menos un turno de trabajo.");
        }
        if ("DIAS".equals(req.tipo()) && req.pasos().stream().allMatch(Objects::nonNull)) {
            throw BusinessException.unprocessable("El ciclo necesita al menos un día de descanso (art. 69 LFT).");
        }
        Set<String> nombres = new HashSet<>();
        for (GrupoRequest g : req.grupos()) {
            if (!nombres.add(g.nombre().trim().toLowerCase(Locale.ROOT))) {
                throw BusinessException.badRequest("Dos grupos tienen el mismo nombre.");
            }
        }
    }

    /** Por semanas, el grupo arranca en lunes. */
    private static LocalDate inicio(String tipo, LocalDate f) {
        return "SEMANAS".equals(tipo) ? f.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) : f;
    }

    private Map<Long, Turno> turnosPorId() {
        return turnos.findAll().stream().collect(Collectors.toMap(Turno::getTurnoId, Function.identity()));
    }

    private RolDto dto(Rol r, Map<Long, Turno> t) {
        List<Paso> pasos = repo.pasos(r.rolId());
        Map<Long, Integer> personas = repo.personasPorGrupo(r.rolId(), LocalDate.now(MX));
        List<PasoDto> ps = pasos.stream().map(p -> {
            Turno x = p.turnoId() == null ? null : t.get(p.turnoId());
            return new PasoDto(p.posicion(), p.turnoId(), x == null ? null : x.getNombre(), x == null ? null : horario(x));
        }).toList();
        Map<Long, GrupoDto> grupos = new LinkedHashMap<>();
        for (Grupo g : repo.grupos(r.rolId())) {
            grupos.put(g.grupoId(), new GrupoDto(g.grupoId(), g.nombre(), g.fechaInicio(), g.activo(),
                    personas.getOrDefault(g.grupoId(), 0)));
        }
        int total = personas.values().stream().mapToInt(Integer::intValue).sum();
        boolean de24 = pasos.stream().map(Paso::turnoId).filter(Objects::nonNull).map(t::get)
                .anyMatch(x -> x != null && x.es24Horas());
        return new RolDto(r.rolId(), r.nombre(), r.tipo(), r.activo(), ps, List.copyOf(grupos.values()), total, de24);
    }

    private static String horario(Turno t) {
        return t.es24Horas() ? "24 h · " + HH.format(t.getHoraEntrada())
                : t.flexible() ? t.horario() : HH.format(t.getHoraEntrada()) + "–" + HH.format(t.getHoraSalida());
    }
}
