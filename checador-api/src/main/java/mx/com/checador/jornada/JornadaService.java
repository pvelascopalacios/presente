package mx.com.checador.jornada;

import lombok.RequiredArgsConstructor;
import mx.com.checador.security.AlcanceService;
import lombok.extern.slf4j.Slf4j;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.checada.Checada;
import mx.com.checador.domain.checada.ChecadaRepository;
import mx.com.checador.domain.empleado.Empleado;
import mx.com.checador.domain.empleado.EmpleadoRepository;
import mx.com.checador.domain.organizacion.Empresa;
import mx.com.checador.domain.organizacion.EmpresaRepository;
import mx.com.checador.domain.horario.*;
import mx.com.checador.horario.TurnoDelDiaService;
import mx.com.checador.domain.incidencia.Incidencia;
import mx.com.checador.domain.incidencia.IncidenciaRepository;
import mx.com.checador.domain.incidencia.TipoIncidencia;
import mx.com.checador.domain.incidencia.TipoIncidenciaRepository;
import mx.com.checador.domain.jornada.EstadoJornada;
import mx.com.checador.domain.jornada.JornadaDia;
import mx.com.checador.domain.jornada.JornadaDiaRepository;
import mx.com.checador.domain.lft.LftParametro;
import mx.com.checador.domain.lft.LftParametroRepository;
import mx.com.checador.jornada.dto.JornadaDiaDto;
import mx.com.checador.jornada.dto.LimitesLftDto;
import mx.com.checador.jornada.dto.SemanaDto;
import mx.com.checador.kiosco.ZonaHorariaService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Motor de jornada: calcula y guarda la jornada de cada día a partir de las checadas válidas,
 * y reevalúa las alertas de la LFT del día y de su semana.
 */
@Slf4j
@Service
@Transactional
@RequiredArgsConstructor
public class JornadaService {

    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");
    private static final int MAX_DIAS_CONSULTA = 93;

    private final AlcanceService alcance;
    private final JornadaDiaRepository repository;
    private final ChecadaRepository checadaRepository;
    private final EmpleadoRepository empleadoRepository;
    private final EmpleadoTurnoRepository asignaciones;
    private final TurnoRepository turnoRepository;
    private final TurnoDiaRepository turnoDiaRepository;
    private final DiaFestivoRepository festivoRepository;
    private final IncidenciaRepository incidenciaRepository;
    private final TipoIncidenciaRepository tipoIncidenciaRepository;
    private final LftParametroRepository lftRepository;
    private final ZonaHorariaService zonas;
    private final AlertaService alertas;
    private final JornadaProperties props;
    private final TurnoDelDiaService turnoDelDia;
    private final mx.com.checador.extra.ExtraRevisiones revisionesExtra;
    private final EmpresaRepository empresaRepository;

    /** Lo que se sabe de un día para un empleado, antes de ver sus checadas. */
    public record Dia(LocalDate fecha, ZoneId zona, Turno turno, boolean descanso, boolean festivo,
                      Incidencia incidencia) {
        public boolean laborable() {
            return turno != null && !descanso && !festivo;
        }
    }

    // ------------------------------------------------------------------
    // Cálculo
    // ------------------------------------------------------------------

    public Dia dia(Empleado e, LocalDate fecha) {
        ZoneId zona = zonas.deSucursal(e.getSucursalId());
        // Turno fijo o el que marca su rol rotativo ese día.
        TurnoDelDiaService.TurnoDelDia td = turnoDelDia.resolver(e.getEmpleadoId(), fecha).orElse(null);
        Turno turno = td == null ? null : td.turno();
        boolean descanso = td != null && td.descanso();
        boolean festivo = festivoRepository.entre(fecha, fecha).stream()
                .anyMatch(f -> f.getSucursalId() == null || f.getSucursalId().equals(e.getSucursalId()));
        Incidencia incidencia = incidenciaRepository.aprobadaEn(e.getEmpleadoId(), fecha).orElse(null);
        return new Dia(fecha, zona, turno, descanso, festivo, incidencia);
    }

    /** Calcula sin guardar (lo usa el tablero en vivo). null = nada que registrar. */
    @Transactional(readOnly = true)
    public JornadaCalculator.Resultado calcular(Empleado e, Dia d, Instant ahora) {
        long horas = Turno.horasMaximas(d.turno(), props.horasMaxTurno());
        Instant desde = d.fecha().atStartOfDay(d.zona()).minusHours(horas).toInstant();
        Instant hasta = d.fecha().plusDays(1).atStartOfDay(d.zona()).plusHours(horas).toInstant();
        List<Checada> checadas = checadaRepository.validasEnRango(e.getEmpleadoId(), desde, hasta);
        int previos = d.turno() != null && d.turno().porSemana() ? minutosSemanaAntesDe(e.getEmpleadoId(), d.fecha()) : 0;
        return JornadaCalculator.calcular(new JornadaCalculator.Entrada(
                d.fecha(), d.zona(), d.turno(), d.descanso(), d.festivo(), d.incidencia() != null, checadas, ahora,
                props, previos));
    }

    /** Turno por semana: minutos de jornada (ordinarios + extra) de lunes al día anterior, ya guardados. */
    private int minutosSemanaAntesDe(Long empleadoId, LocalDate fecha) {
        LocalDate lunes = ResumenSemana.lunesDe(fecha);
        if (!lunes.isBefore(fecha)) {
            return 0;
        }
        return repository.enRango(lunes, fecha.minusDays(1), empleadoId).stream()
                .mapToInt(j -> j.getMinutosOrdinarios() + j.getMinutosExtra())
                .sum();
    }

    /**
     * Recalcula y guarda la jornada de un día. Con turno por semana, lo que se trabajó ese día cambia dónde empieza
     * la extra de los días siguientes: se recalculan también los que ya pasaron en esa semana.
     */
    public Optional<JornadaDia> recalcular(Empleado e, LocalDate fecha, Instant ahora) {
        Optional<JornadaDia> r = recalcularDia(e, fecha, ahora);
        boolean semanal = r.map(JornadaDia::getTurnoId).flatMap(turnoRepository::findById)
                .map(Turno::porSemana).orElse(false);
        if (semanal) {
            LocalDate hoy = ahora.atZone(zonas.deSucursal(e.getSucursalId())).toLocalDate();
            LocalDate domingo = ResumenSemana.lunesDe(fecha).plusDays(6);
            for (LocalDate f = fecha.plusDays(1); !f.isAfter(domingo) && !f.isAfter(hoy); f = f.plusDays(1)) {
                recalcularDia(e, f, ahora);
            }
        }
        return r;
    }

    /** Recalcula y guarda la jornada de un día; después reevalúa las alertas del día y de la semana. */
    private Optional<JornadaDia> recalcularDia(Empleado e, LocalDate fecha, Instant ahora) {
        Optional<JornadaDia> existente = repository.porEmpleadoYFecha(e.getEmpleadoId(), fecha);
        // Antes del inicio de operación de la empresa (instalación y pruebas) no se guarda jornada:
        // no cuentan faltas ni salen en reportes. Las checadas sí quedan guardadas.
        LocalDate inicio = empresaRepository.findById(e.getEmpresaId()).map(Empresa::getInicioOperacion).orElse(null);
        boolean contratado = (inicio == null || !fecha.isBefore(inicio))
                && !fecha.isBefore(e.getFechaIngreso())
                && (e.getFechaBaja() == null || !fecha.isAfter(e.getFechaBaja()));
        Dia d = dia(e, fecha);
        JornadaCalculator.Resultado r = contratado ? calcular(e, d, ahora) : null;

        JornadaDia j = null;
        if (r == null) {
            existente.ifPresent(x -> {
                repository.delete(x);
                repository.flush();
            });
        } else {
            j = existente.orElseGet(JornadaDia::new);
            j.setEmpresaId(e.getEmpresaId());
            j.setEmpleadoId(e.getEmpleadoId());
            j.setFecha(fecha);
            j.setSucursalId(e.getSucursalId());
            j.setTurnoId(d.turno() == null ? null : d.turno().getTurnoId());
            j.setIncidenciaId(r.estado() == EstadoJornada.INCIDENCIA ? d.incidencia().getIncidenciaId() : null);
            j.setEstado(r.estado());
            j.setEntrada(r.entrada());
            j.setSalida(r.salida());
            j.setChecadas((short) r.checadas());
            j.setMinutosTrabajados(r.trabajados());
            j.setMinutosComida(r.comida());
            j.setMinutosOrdinarios(r.ordinarios());
            j.setMinutosExtra(r.extra());
            j.setMinutosDescansoTrabajado(r.descansoTrabajado());
            j.setMinutosRetardo(r.retardo());
            j.setMinutosSalidaAnticipada(r.salidaAnticipada());
            j.setComidaInicio(r.comidaInicio());
            j.setComidaFin(r.comidaFin());
            j.setMinutosComidaExceso(r.comidaExceso());
            j.setComidaNoChecada(r.comidaNoChecada());
            var aprobacion = revisionesExtra.para(e.getEmpleadoId(), fecha, r.extra());
            j.setExtraEstado(aprobacion.estado());
            j.setMinutosExtraAprobados(aprobacion.aprobados());
            j.setCalculadoEn(ahora);
            j = repository.saveAndFlush(j);
        }

        LftParametro lft = lft(fecha);
        alertas.evaluarDia(e, fecha, j, lft, d.zona());
        LocalDate lunes = ResumenSemana.lunesDe(fecha);
        alertas.evaluarSemana(e, resumen(e.getEmpleadoId(), lunes));
        return Optional.ofNullable(j);
    }

    /**
     * Después de registrar o corregir una checada: recalcula el día de esa checada y el anterior
     * (la salida de un turno nocturno cae al día siguiente). Transacción propia: si algo falla aquí,
     * la checada ya quedó guardada y la tarea de cierre lo vuelve a intentar.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recalcularAlrededor(Long empleadoId, Instant momento) {
        Empleado e = empleadoRepository.findById(empleadoId).orElse(null);
        if (e == null) {
            return;
        }
        Instant ahora = Instant.now();
        ZoneId zona = zonas.deSucursal(e.getSucursalId());
        LocalDate hoy = ahora.atZone(zona).toLocalDate();
        LocalDate fecha = momento.atZone(zona).toLocalDate();
        for (LocalDate f : List.of(fecha.minusDays(1), fecha)) {
            if (!f.isAfter(hoy)) {
                recalcular(e, f, ahora);
            }
        }
    }

    /** Después de aprobar o cancelar una incidencia: recalcula sus días ya transcurridos (transacción propia). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recalcularPeriodo(Long empleadoId, LocalDate desde, LocalDate hasta) {
        Empleado e = empleadoRepository.findById(empleadoId).orElse(null);
        if (e == null) {
            return;
        }
        Instant ahora = Instant.now();
        LocalDate hoy = ahora.atZone(zonas.deSucursal(e.getSucursalId())).toLocalDate();
        LocalDate fin = hasta.isAfter(hoy) ? hoy : hasta;
        for (LocalDate f = desde; !f.isAfter(fin); f = f.plusDays(1)) {
            recalcular(e, f, ahora);
        }
    }

    /** Días laborables de un empleado en un periodo según su turno de cada día (sin descansos ni festivos). */
    @Transactional(readOnly = true)
    public int diasLaborables(Empleado e, LocalDate desde, LocalDate hasta) {
        int n = 0;
        for (LocalDate f = desde; !f.isAfter(hasta); f = f.plusDays(1)) {
            Dia d = dia(e, f);
            boolean laborable = d.turno() == null
                    ? f.getDayOfWeek() != DayOfWeek.SUNDAY && !d.festivo()   // sin turno: lunes a sábado
                    : d.laborable();
            if (laborable) {
                n++;
            }
        }
        return n;
    }

    /** Recalcula a mano un rango (p. ej. después de cambiar turnos o días festivos). */
    public int recalcularRango(LocalDate desde, LocalDate hasta, Long empleadoId) {
        validarRango(desde, hasta);
        Instant ahora = Instant.now();
        List<Empleado> empleados = empleadoId == null
                ? empleadoRepository.activos(0)
                : List.of(empleadoRepository.findById(empleadoId)
                        .orElseThrow(() -> BusinessException.notFound("El empleado no existe.")));
        int n = 0;
        for (Empleado e : empleados) {
            LocalDate hoy = ahora.atZone(zonas.deSucursal(e.getSucursalId())).toLocalDate();
            LocalDate fin = hasta.isAfter(hoy) ? hoy : hasta;
            for (LocalDate f = desde; !f.isAfter(fin); f = f.plusDays(1)) {
                if (recalcular(e, f, ahora).isPresent()) {
                    n++;
                }
            }
        }
        return n;
    }

    /**
     * Cierre del día (tarea programada): recalcula los últimos días ya terminados de todos los activos.
     * Así quedan las faltas, los días sin salida y las checadas que llegaron tarde sin conexión.
     */
    public int cerrarDias() {
        Instant ahora = Instant.now();
        int n = 0;
        for (Empleado e : empleadoRepository.activos(0)) {
            LocalDate hoy = ahora.atZone(zonas.deSucursal(e.getSucursalId())).toLocalDate();
            for (int i = props.diasCierre(); i >= 1; i--) {
                if (recalcular(e, hoy.minusDays(i), ahora).isPresent()) {
                    n++;
                }
            }
        }
        return n;
    }

    // ------------------------------------------------------------------
    // Consultas
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<JornadaDiaDto> listar(LocalDate desde, LocalDate hasta, Long empleadoId) {
        validarRango(desde, hasta);
        alcance.exigir(empleadoId);
        return alcance.filtrar(dtos(repository.enRango(desde, hasta, empleadoId == null ? 0L : empleadoId)),
                JornadaDiaDto::empleadoId);
    }

    /** Todas las jornadas guardadas de un empleado en un periodo, sin límite de días (expediente de jornada). */
    @Transactional(readOnly = true)
    public List<JornadaDiaDto> historial(Long empleadoId, LocalDate desde, LocalDate hasta) {
        return dtos(repository.enRango(desde, hasta, empleadoId));
    }

    /** Resumen de la semana (lunes a domingo) que contiene la fecha; uno por empleado activo, o solo el indicado. */
    @Transactional(readOnly = true)
    public List<SemanaDto> semana(LocalDate fecha, Long empleadoId) {
        LocalDate lunes = ResumenSemana.lunesDe(fecha);
        alcance.exigir(empleadoId);
        List<Empleado> empleados = empleadoId == null
                ? alcance.filtrar(empleadoRepository.activos(0), Empleado::getEmpleadoId)
                : List.of(empleadoRepository.findById(empleadoId)
                        .orElseThrow(() -> BusinessException.notFound("El empleado no existe.")));
        Map<Long, List<JornadaDia>> porEmpleado = repository.enRango(lunes, lunes.plusDays(6),
                        empleadoId == null ? 0L : empleadoId).stream()
                .collect(Collectors.groupingBy(JornadaDia::getEmpleadoId));
        LftParametro lft = lft(lunes);
        LimitesLftDto limites = limites(lft);
        // Turnos por semana: la meta de horas (para mostrar cuánto lleva y cuánto le faltó).
        Map<Long, Turno> semanales = turnoRepository.findAllById(porEmpleado.values().stream().flatMap(List::stream)
                        .map(JornadaDia::getTurnoId).filter(java.util.Objects::nonNull).collect(Collectors.toSet()))
                .stream().filter(Turno::porSemana).collect(Collectors.toMap(Turno::getTurnoId, t -> t));
        List<SemanaDto> out = new ArrayList<>();
        for (Empleado e : empleados) {
            List<JornadaDia> dias = porEmpleado.getOrDefault(e.getEmpleadoId(), List.of());
            ResumenSemana s = ResumenSemana.de(lunes, dias, lft);
            Integer meta = dias.stream().map(JornadaDia::getTurnoId).filter(semanales::containsKey)
                    .reduce((a, b) -> b).map(id -> (int) semanales.get(id).getMinutosSemana()).orElse(null);
            int faltantes = meta == null ? 0 : Math.max(0, meta - s.ordinarios() - s.extra());
            out.add(new SemanaDto(e.getEmpleadoId(), e.getNumeroEmpleado(), e.getNombreCompleto(), lunes,
                    lunes.plusDays(6), s.diasTrabajados(), s.faltas(), s.retardos(), s.diasConExtra(),
                    s.trabajados(), s.ordinarios(), s.extra(), s.extraDobles(), s.extraTriples(),
                    s.extraFueraDeLey(), s.descansoTrabajado(), Horas.decimal(s.extra()), s.porcentajeTope(),
                    limites, dtos(dias), s.pagableDobles(), s.pagableTriples(), s.porAprobar(), s.noAutorizada(),
                    meta, faltantes));
        }
        return out;
    }

    /** Minutos extra ya guardados en la semana antes de una fecha (para sumar el día en curso). */
    @Transactional(readOnly = true)
    public Map<Long, Integer> extraSemanaAntesDe(LocalDate fecha) {
        LocalDate lunes = ResumenSemana.lunesDe(fecha);
        if (!lunes.isBefore(fecha)) {
            return Map.of();
        }
        return repository.enRango(lunes, fecha.minusDays(1), 0L).stream()
                .collect(Collectors.groupingBy(JornadaDia::getEmpleadoId,
                        Collectors.summingInt(JornadaDia::getMinutosExtra)));
    }

    @Transactional(readOnly = true)
    public LftParametro lft(LocalDate fecha) {
        return lftRepository.findVigente(fecha)
                .or(() -> lftRepository.findSiguiente(fecha))
                .orElseThrow(() -> new IllegalStateException("No hay parámetros de la LFT cargados"));
    }

    ResumenSemana resumen(Long empleadoId, LocalDate lunes) {
        return ResumenSemana.de(lunes, repository.enRango(lunes, lunes.plusDays(6), empleadoId), lft(lunes));
    }

    /** incidencia_id → nombre del tipo ("Vacaciones", "Incapacidad del IMSS"…). */
    private Map<Long, String> nombresDeIncidencias(Set<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        List<Incidencia> lista = incidenciaRepository.findAllById(ids);
        Map<Long, String> tipos = tipoIncidenciaRepository.findAllById(
                        lista.stream().map(Incidencia::getTipoIncidenciaId).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(TipoIncidencia::getTipoIncidenciaId, TipoIncidencia::getNombre));
        return lista.stream().collect(Collectors.toMap(Incidencia::getIncidenciaId,
                i -> tipos.getOrDefault(i.getTipoIncidenciaId(), "Incidencia")));
    }

    /** Nombre del tipo de una incidencia (para el tablero). */
    @Transactional(readOnly = true)
    public String nombreTipo(Incidencia i) {
        return tipoIncidenciaRepository.findById(i.getTipoIncidenciaId()).map(TipoIncidencia::getNombre).orElse("Incidencia");
    }

    private static LimitesLftDto limites(LftParametro l) {
        return new LimitesLftDto(l.getVigenteDesde(), l.getJornadaMaxSemanal(), l.getExtraMaxSemanal(),
                l.getExtraMaxHorasDia(), l.getExtraMaxDiasSemana(), l.getExcedenteMaxSemanal(),
                l.getJornadaTotalMaxDia());
    }

    private static void validarRango(LocalDate desde, LocalDate hasta) {
        if (hasta.isBefore(desde)) {
            throw BusinessException.badRequest("La fecha final no puede ser anterior a la inicial.");
        }
        if (ChronoUnit.DAYS.between(desde, hasta) >= MAX_DIAS_CONSULTA) {
            throw BusinessException.badRequest("El rango máximo es de " + MAX_DIAS_CONSULTA + " días.");
        }
    }

    private List<JornadaDiaDto> dtos(List<JornadaDia> lista) {
        Set<Long> empleadoIds = lista.stream().map(JornadaDia::getEmpleadoId).collect(Collectors.toSet());
        Map<Long, Empleado> empleados = empleadoRepository.findAllById(empleadoIds).stream()
                .collect(Collectors.toMap(Empleado::getEmpleadoId, Function.identity()));
        Set<Long> turnoIds = lista.stream().map(JornadaDia::getTurnoId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Turno> turnos = turnoRepository.findAllById(turnoIds).stream()
                .collect(Collectors.toMap(Turno::getTurnoId, Function.identity()));
        Map<Long, String> incidencias = nombresDeIncidencias(lista.stream().map(JornadaDia::getIncidenciaId)
                .filter(Objects::nonNull).collect(Collectors.toSet()));
        Map<Long, ZoneId> zonaPorSucursal = new HashMap<>();
        return lista.stream().map(j -> {
            Empleado e = empleados.get(j.getEmpleadoId());
            Turno t = j.getTurnoId() == null ? null : turnos.get(j.getTurnoId());
            ZoneId zona = zonaPorSucursal.computeIfAbsent(j.getSucursalId(), zonas::deSucursal);
            return new JornadaDiaDto(j.getEmpleadoId(),
                    e == null ? null : e.getNumeroEmpleado(), e == null ? null : e.getNombreCompleto(),
                    j.getFecha(), j.getEstado().name(),
                    j.getIncidenciaId() == null ? null : incidencias.get(j.getIncidenciaId()),
                    t == null ? null : t.getNombre() + " " + t.horario(),
                    j.getEntrada() == null ? null : HORA.format(j.getEntrada().atZone(zona)),
                    j.getSalida() == null ? null : HORA.format(j.getSalida().atZone(zona)),
                    j.getChecadas(), j.getMinutosTrabajados(), j.getMinutosComida(), j.getMinutosOrdinarios(),
                    j.getMinutosExtra(), j.getMinutosDescansoTrabajado(), j.getMinutosRetardo(),
                    j.getMinutosSalidaAnticipada(), Horas.hm(j.getMinutosTrabajados()), Horas.decimal(j.getMinutosExtra()),
                    t == null ? null : t.tipoJornada().name(),
                    j.getComidaInicio() == null ? null : HORA.format(j.getComidaInicio().atZone(zona)),
                    j.getComidaFin() == null ? null : HORA.format(j.getComidaFin().atZone(zona)),
                    j.getMinutosComidaExceso() == null ? 0 : j.getMinutosComidaExceso(),
                    Boolean.TRUE.equals(j.getComidaNoChecada()),
                    j.getExtraEstado(), j.getMinutosExtraAprobados());
        }).toList();
    }
}
