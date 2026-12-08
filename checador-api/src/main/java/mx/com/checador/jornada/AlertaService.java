package mx.com.checador.jornada;

import lombok.RequiredArgsConstructor;
import mx.com.checador.security.AlcanceService;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.empleado.Empleado;
import mx.com.checador.domain.empleado.EmpleadoRepository;
import mx.com.checador.domain.jornada.*;
import mx.com.checador.domain.lft.LftParametro;
import mx.com.checador.jornada.dto.AlertaDto;
import mx.com.checador.security.CurrentUserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Alertas de la LFT. Se reevalúan cada vez que se recalcula una jornada:
 * si la condición se cumple se crea (o se actualiza); si deja de cumplirse
 * (p. ej. por una corrección) y nadie la atendió, pasa a SIN_EFECTO.
 */
@Service
@Transactional
@RequiredArgsConstructor
public class AlertaService {

    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");

    private final AlcanceService alcance;
    private final AlertaRepository repository;
    private final EmpleadoRepository empleadoRepository;
    private final CurrentUserService currentUser;
    private final BitacoraService bitacora;
    private final JornadaProperties props;

    /** Alertas de un día: sin salida, extra diaria y jornada total diaria. */
    public void evaluarDia(Empleado e, LocalDate fecha, JornadaDia j, LftParametro lft, ZoneId zona) {
        boolean sinSalida = j != null && j.getEstado() == EstadoJornada.SIN_SALIDA;
        sincronizar(e, TipoAlerta.SIN_SALIDA, fecha, sinSalida,
                sinSalida ? "Entró a las " + HORA.format(j.getEntrada().atZone(zona)) + " y no registró salida. "
                        + "Solicita la corrección para que su jornada se calcule." : null,
                null, null);

        int extra = j == null ? 0 : j.getMinutosExtra();
        int topeDia = ResumenSemana.minutos(lft.getExtraMaxHorasDia());
        sincronizar(e, TipoAlerta.EXTRA_DIARIA_EXCEDIDA, fecha, extra > topeDia,
                "Hizo " + Horas.h(extra) + " extra en el día; el máximo es " + Horas.h(lft.getExtraMaxHorasDia()) + ".",
                Horas.decimal(extra), lft.getExtraMaxHorasDia());

        int total = j == null ? 0 : j.getMinutosTrabajados();
        int topeTotal = ResumenSemana.minutos(lft.getJornadaTotalMaxDia());
        sincronizar(e, TipoAlerta.JORNADA_DIARIA_EXCEDIDA, fecha, total > topeTotal,
                "Trabajó " + Horas.h(total) + " en el día; el máximo entre jornada ordinaria y extra es "
                        + Horas.h(lft.getJornadaTotalMaxDia()) + " (art. 68 LFT).",
                Horas.decimal(total), lft.getJornadaTotalMaxDia());
    }

    /** Alertas de la semana: cerca del tope, tope rebasado, fuera de ley y días con extra. */
    public void evaluarSemana(Empleado e, ResumenSemana s) {
        LftParametro lft = s.lft();
        int tope = s.topeExtra();
        int excedente = ResumenSemana.minutos(lft.getExcedenteMaxSemanal());
        BigDecimal horasExtra = Horas.decimal(s.extra());
        String lleva = "Lleva " + Horas.h(s.extra()) + " extra esta semana";

        sincronizar(e, TipoAlerta.EXTRA_CERCA_LIMITE, s.lunes(),
                tope > 0 && s.extra() * 100L >= (long) tope * props.cercaLimitePorciento(),
                lleva + " de un máximo de " + Horas.h(lft.getExtraMaxSemanal()) + " (" + s.porcentajeTope() + " %).",
                horasExtra, lft.getExtraMaxSemanal());

        sincronizar(e, TipoAlerta.EXTRA_SEMANAL_EXCEDIDA, s.lunes(), s.extra() > tope,
                lleva + ": pasó el tope de " + Horas.h(lft.getExtraMaxSemanal()) + " (art. 66 LFT). "
                        + "Las horas de más se pagan al triple (art. 68).",
                horasExtra, lft.getExtraMaxSemanal());

        BigDecimal maximo = lft.getExtraMaxSemanal().add(lft.getExcedenteMaxSemanal());
        sincronizar(e, TipoAlerta.EXTRA_FUERA_DE_LEY, s.lunes(), s.extra() > tope + excedente,
                lleva + ": pasa el máximo permitido de " + Horas.h(maximo) + " (art. 68 LFT).",
                horasExtra, maximo);

        sincronizar(e, TipoAlerta.DIAS_EXTRA_EXCEDIDOS, s.lunes(), s.diasConExtra() > lft.getExtraMaxDiasSemana(),
                "Hizo tiempo extra " + s.diasConExtra() + " días esta semana; el máximo son "
                        + lft.getExtraMaxDiasSemana() + " días (art. 66 LFT).",
                BigDecimal.valueOf(s.diasConExtra()), BigDecimal.valueOf(lft.getExtraMaxDiasSemana()));
    }

    private void sincronizar(Empleado e, TipoAlerta tipo, LocalDate fecha, boolean activa, String detalle,
                             BigDecimal valor, BigDecimal limite) {
        Optional<Alerta> existente = repository.buscar(e.getEmpleadoId(), tipo.name(), fecha);
        if (activa) {
            Alerta a = existente.orElseGet(() -> {
                Alerta n = new Alerta();
                n.setEmpresaId(e.getEmpresaId());
                n.setEmpleadoId(e.getEmpleadoId());
                n.setTipo(tipo);
                n.setFechaReferencia(fecha);
                return n;
            });
            if (a.getEstado() == Alerta.Estado.SIN_EFECTO) {
                a.setEstado(Alerta.Estado.ABIERTA);
            }
            a.setDetalle(detalle);
            a.setValor(valor);
            a.setLimite(limite);
            repository.save(a);
        } else {
            existente.filter(a -> a.getEstado() == Alerta.Estado.ABIERTA).ifPresent(a -> {
                a.setEstado(Alerta.Estado.SIN_EFECTO);
                repository.save(a);
            });
        }
    }

    @Transactional(readOnly = true)
    public List<AlertaDto> listar(Alerta.Estado estado, LocalDate desde, LocalDate hasta) {
        return alcance.filtrar(dtos(repository.listar(estado == null ? "" : estado.name(), desde, hasta)),
                AlertaDto::empleadoId);
    }

    @Transactional(readOnly = true)
    public long abiertas() {
        if (alcance.limitado()) {
            return listar(Alerta.Estado.ABIERTA, LocalDate.of(2000, 1, 1), LocalDate.now().plusYears(1)).size();
        }
        return repository.abiertas();
    }

    public AlertaDto atender(Long id, String nota) {
        Alerta a = repository.findById(id).orElseThrow(() -> BusinessException.notFound("La alerta no existe."));
        if (a.getEstado() == Alerta.Estado.ATENDIDA) {
            throw BusinessException.conflict("Esta alerta ya fue atendida.");
        }
        AlertaDto antes = dtos(List.of(a)).get(0);
        a.setEstado(Alerta.Estado.ATENDIDA);
        a.setNota(nota.trim());
        a.setAtendidaPor(currentUser.requerido().usuarioId());
        a.setAtendidaEn(Instant.now());
        a = repository.saveAndFlush(a);
        AlertaDto despues = dtos(List.of(a)).get(0);
        bitacora.registrar("ATENCION", "alerta", id, antes, despues);
        return despues;
    }

    private List<AlertaDto> dtos(List<Alerta> lista) {
        Set<Long> ids = lista.stream().map(Alerta::getEmpleadoId).collect(Collectors.toSet());
        Map<Long, Empleado> empleados = empleadoRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Empleado::getEmpleadoId, Function.identity()));
        return lista.stream().map(a -> {
            Empleado e = empleados.get(a.getEmpleadoId());
            return new AlertaDto(a.getAlertaId(), a.getEmpleadoId(),
                    e == null ? null : e.getNumeroEmpleado(), e == null ? null : e.getNombreCompleto(),
                    a.getTipo().name(), a.getTipo().semanal(), a.getFechaReferencia(), a.getDetalle(),
                    a.getValor(), a.getLimite(), a.getEstado().name(), a.getNota(), a.getAtendidaEn(), a.getCreadoEn());
        }).toList();
    }
}
