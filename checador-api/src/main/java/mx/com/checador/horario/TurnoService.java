package mx.com.checador.horario;

import lombok.RequiredArgsConstructor;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.horario.TipoJornada;
import mx.com.checador.domain.horario.Turno;
import mx.com.checador.domain.horario.TurnoDia;
import mx.com.checador.domain.horario.TurnoDiaRepository;
import mx.com.checador.domain.horario.TurnoRepository;
import mx.com.checador.domain.lft.LftParametro;
import mx.com.checador.domain.lft.LftParametroRepository;
import mx.com.checador.horario.dto.TurnoDto;
import mx.com.checador.horario.dto.TurnoRequest;
import mx.com.checador.horario.dto.TurnoResultado;
import mx.com.checador.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Transactional
@RequiredArgsConstructor
public class TurnoService {

    private static final ZoneId MX = ZoneId.of("America/Mexico_City");
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", Locale.of("es", "MX"));

    private final TurnoRepository repository;
    private final TurnoDiaRepository diaRepository;
    private final LftParametroRepository lftRepository;
    private final BitacoraService bitacora;

    @Transactional(readOnly = true)
    public List<TurnoDto> listar() {
        Map<Long, List<Integer>> dias = diaRepository.todos().stream()
                .filter(d -> !Boolean.TRUE.equals(d.getEsDescanso()))
                .collect(Collectors.groupingBy(TurnoDia::getTurnoId,
                        Collectors.mapping(d -> d.getDiaSemana().intValue(), Collectors.toList())));
        return repository.listar().stream()
                .map(t -> dto(t, dias.getOrDefault(t.getTurnoId(), List.of())))
                .toList();
    }

    @Transactional(readOnly = true)
    public TurnoDto obtenerDto(Long id) {
        return dto(obtener(id), laborables(id));
    }

    public TurnoResultado crear(TurnoRequest req) {
        Turno t = new Turno();
        t.setEmpresaId(TenantContext.require());
        List<Integer> dias = aplicar(t, req);
        List<String> avisos = validarJornada(t, dias);
        t = repository.saveAndFlush(t);
        guardarDias(t, dias);
        TurnoDto dto = dto(t, dias);
        bitacora.registrar("ALTA", "turno", t.getTurnoId(), null, dto);
        return new TurnoResultado(dto, avisos);
    }

    public TurnoResultado actualizar(Long id, TurnoRequest req) {
        Turno t = obtener(id);
        TurnoDto antes = dto(t, laborables(id));
        List<Integer> dias = aplicar(t, req);
        List<String> avisos = validarJornada(t, dias);
        t = repository.saveAndFlush(t);
        diaRepository.borrarPorTurno(id);
        guardarDias(t, dias);
        TurnoDto dto = dto(t, dias);
        bitacora.registrar("CAMBIO", "turno", id, antes, dto);
        return new TurnoResultado(dto, avisos);
    }

    public TurnoDto cambiarEstado(Long id, boolean activo) {
        Turno t = obtener(id);
        List<Integer> dias = laborables(id);
        TurnoDto antes = dto(t, dias);
        t.setActivo(activo);
        t = repository.saveAndFlush(t);
        TurnoDto dto = dto(t, dias);
        bitacora.registrar(activo ? "REACTIVACION" : "BAJA", "turno", id, antes, dto);
        return dto;
    }

    Turno obtener(Long id) {
        return repository.findById(id).orElseThrow(() -> BusinessException.notFound("El turno no existe."));
    }

    private List<Integer> laborables(Long turnoId) {
        return diaRepository.porTurno(turnoId).stream()
                .filter(d -> !Boolean.TRUE.equals(d.getEsDescanso()))
                .map(d -> d.getDiaSemana().intValue())
                .toList();
    }

    private static List<Integer> aplicar(Turno t, TurnoRequest req) {
        // Entrada y salida a la misma hora = turno de 24 horas (sale al día siguiente).
        List<Integer> dias = new TreeSet<>(req.diasLaborables()).stream().toList();
        if (dias.size() != req.diasLaborables().size()) {
            throw BusinessException.badRequest("Un día aparece repetido en los días laborables.");
        }
        if (dias.size() == 7) {
            throw BusinessException.unprocessable("El turno necesita al menos un día de descanso a la semana (art. 69 LFT).");
        }
        t.setNombre(req.nombre().trim());
        t.setToleranciaMin(req.toleranciaMin().shortValue());
        t.setComidaMin(req.comidaMin().shortValue());
        aplicarHorario(t, req);
        if (!t.porSemana() && t.minutosJornada() <= 0) {
            throw BusinessException.badRequest("El tiempo de comida es mayor o igual que la jornada.");
        }
        aplicarComida(t, req);
        return dias;
    }

    /**
     * Fijo: entrada y salida. Flexible por día: rango de entrada y horas; la salida de referencia es el fin del
     * rango más las horas y la comida. Flexible por semana: horas a la semana; ventana de referencia 06:00–22:00
     * (solo para el tablero y el aviso de equipos).
     */
    private static void aplicarHorario(Turno t, TurnoRequest req) {
        String tipo = req.horarioTipo() == null ? "FIJO" : req.horarioTipo();
        t.setHorarioTipo(tipo);
        switch (tipo) {
            case "DIA" -> {
                if (req.horaEntrada() == null || req.entradaHasta() == null) {
                    throw BusinessException.badRequest("Indica entre qué horas se puede entrar.");
                }
                if (req.entradaHasta().isBefore(req.horaEntrada())) {
                    throw BusinessException.badRequest("La hora final del rango de entrada debe ser después de la inicial.");
                }
                if (req.minutosDia() == null) {
                    throw BusinessException.badRequest("Indica cuántas horas se trabajan al día.");
                }
                t.setHoraEntrada(req.horaEntrada());
                t.setEntradaHasta(req.entradaHasta());
                t.setMinutosDia(req.minutosDia().shortValue());
                t.setMinutosSemana(null);
                t.setHoraSalida(req.entradaHasta().plusMinutes(req.minutosDia() + t.getComidaMin()));
                t.setToleranciaMin((short) 0);
            }
            case "SEMANA" -> {
                if (req.minutosSemana() == null) {
                    throw BusinessException.badRequest("Indica cuántas horas se trabajan a la semana.");
                }
                t.setMinutosSemana(req.minutosSemana().shortValue());
                t.setMinutosDia(null);
                t.setEntradaHasta(null);
                t.setHoraEntrada(LocalTime.of(6, 0));
                t.setHoraSalida(LocalTime.of(22, 0));
                t.setToleranciaMin((short) 0);
            }
            default -> {
                if (req.horaEntrada() == null || req.horaSalida() == null) {
                    throw BusinessException.badRequest("Indica la hora de entrada y de salida.");
                }
                t.setHoraEntrada(req.horaEntrada());
                t.setHoraSalida(req.horaSalida());
                t.setEntradaHasta(null);
                t.setMinutosDia(null);
                t.setMinutosSemana(null);
            }
        }
    }

    /** Comida checada: rango de salida a comer dentro del turno. Null en el modo = no cambia. */
    private static void aplicarComida(Turno t, TurnoRequest req) {
        if (req.comidaModo() == null) {
            return;
        }
        if (req.comidaToleranciaMin() != null) {
            t.setComidaToleranciaMin(req.comidaToleranciaMin().shortValue());
        }
        if ("FIJA".equals(req.comidaModo())) {
            t.setComidaModo("FIJA");
            // El rango se conserva por si la vuelven a activar.
            if (req.comidaDesde() != null && req.comidaHasta() != null) {
                t.setComidaDesde(req.comidaDesde());
                t.setComidaHasta(req.comidaHasta());
            }
            return;
        }
        if (req.comidaDesde() == null || req.comidaHasta() == null) {
            throw BusinessException.badRequest("Indica entre qué horas se sale a comer.");
        }
        if (t.getComidaMin() == null || t.getComidaMin() <= 0) {
            throw BusinessException.badRequest("Para checar la comida, indica cuántos minutos dura.");
        }
        boolean cruza = !t.getHoraSalida().isAfter(t.getHoraEntrada());
        if (cruza) {
            throw BusinessException.unprocessable(
                    "La comida checada todavía no está disponible para turnos que terminan al día siguiente.");
        }
        if (!req.comidaDesde().isBefore(req.comidaHasta())) {
            throw BusinessException.badRequest("La hora inicial del rango de comida debe ser antes que la final.");
        }
        if (req.comidaDesde().isBefore(t.getHoraEntrada()) || !req.comidaDesde().isBefore(t.getHoraSalida())) {
            throw BusinessException.badRequest("El rango de comida debe empezar dentro del horario del turno.");
        }
        t.setComidaModo("CHECADA");
        t.setComidaDesde(req.comidaDesde());
        t.setComidaHasta(req.comidaHasta());
    }

    /**
     * Rechaza turnos cuya jornada ordinaria semanal pase el máximo legal vigente
     * y avisa si el siguiente cambio de la ley (p. ej. 46 h en 2027) lo dejará fuera.
     */
    private List<String> validarJornada(Turno t, List<Integer> dias) {
        BigDecimal horas = horasSemana(t, dias);
        LocalDate hoy = LocalDate.now(MX);
        LftParametro vigente = lftRepository.findVigente(hoy)
                .orElseThrow(() -> new IllegalStateException("No hay parámetros LFT vigentes para " + hoy));
        if (horas.compareTo(vigente.getJornadaMaxSemanal()) > 0) {
            throw BusinessException.unprocessable("Este turno suma " + horas.stripTrailingZeros().toPlainString()
                    + " h ordinarias a la semana; el máximo legal vigente es "
                    + vigente.getJornadaMaxSemanal().stripTrailingZeros().toPlainString() + " h.");
        }
        List<String> avisos = new ArrayList<>();
        TipoJornada tipo = t.tipoJornada();
        if (!t.porSemana() && t.minutosJornada() > tipo.maxMinutosDia()) {
            long sobra = t.minutosJornada() - tipo.maxMinutosDia();
            avisos.add("Jornada " + tipo.etiqueta().toLowerCase() + ": el máximo legal es de "
                    + BigDecimal.valueOf(tipo.maxMinutosDia()).divide(BigDecimal.valueOf(60), 1, RoundingMode.HALF_UP)
                            .stripTrailingZeros().toPlainString()
                    + " h por día (art. 61 LFT) y este turno tiene "
                    + BigDecimal.valueOf(t.minutosJornada()).divide(BigDecimal.valueOf(60), 1, RoundingMode.HALF_UP)
                            .stripTrailingZeros().toPlainString()
                    + " h de trabajo. Cada día " + sobra + " min contarán como tiempo extra.");
        }
        lftRepository.findSiguiente(hoy).ifPresent(sig -> {
            if (horas.compareTo(sig.getJornadaMaxSemanal()) > 0) {
                avisos.add("A partir del " + FECHA.format(sig.getVigenteDesde()) + " el máximo legal baja a "
                        + sig.getJornadaMaxSemanal().stripTrailingZeros().toPlainString() + " h y este turno suma "
                        + horas.stripTrailingZeros().toPlainString() + " h. Habrá que ajustarlo antes de esa fecha.");
            }
        });
        return avisos;
    }

    private void guardarDias(Turno t, List<Integer> laborables) {
        Set<Integer> set = new HashSet<>(laborables);
        List<TurnoDia> filas = new ArrayList<>();
        for (int d = 1; d <= 7; d++) {
            TurnoDia td = new TurnoDia();
            td.setEmpresaId(t.getEmpresaId());
            td.setTurnoId(t.getTurnoId());
            td.setDiaSemana((short) d);
            td.setEsDescanso(!set.contains(d));
            filas.add(td);
        }
        diaRepository.saveAllAndFlush(filas);
    }

    private static BigDecimal horasSemana(Turno t, List<Integer> dias) {
        long minutos = t.porSemana() ? t.getMinutosSemana() : t.minutosJornada() * dias.size();
        return BigDecimal.valueOf(minutos)
                .divide(BigDecimal.valueOf(60), 1, RoundingMode.HALF_UP);
    }

    private static TurnoDto dto(Turno t, List<Integer> dias) {
        return new TurnoDto(t.getTurnoId(), t.getNombre(), t.getHoraEntrada(), t.getHoraSalida(), t.getCruzaMedianoche(),
                t.getToleranciaMin(), t.getComidaMin(), t.minutosJornada(), t.tipoJornada().name(),
                t.tipoJornada().maxMinutosDia(), horasSemana(t, dias), dias, t.getActivo(),
                t.getComidaModo(), t.getComidaToleranciaMin(), t.getComidaDesde(), t.getComidaHasta(),
                t.getHorarioTipo(), t.getEntradaHasta(), t.getMinutosDia(), t.getMinutosSemana(), t.horario());
    }
}
