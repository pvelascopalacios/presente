package mx.com.checador.jornada;

import lombok.RequiredArgsConstructor;
import mx.com.checador.security.AlcanceService;
import mx.com.checador.domain.empleado.Empleado;
import mx.com.checador.domain.empleado.EmpleadoRepository;
import mx.com.checador.domain.horario.Turno;
import mx.com.checador.domain.lft.LftParametro;
import mx.com.checador.jornada.dto.EnVivoDto;
import mx.com.checador.jornada.dto.EnVivoEmpleadoDto;
import mx.com.checador.kiosco.ZonaHorariaService;
import mx.com.checador.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Tablero en vivo del panel: se calcula al momento con las checadas, sin esperar al cierre del día. */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class PanelService {

    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");

    /** Orden en la lista: primero los que requieren atención. */
    private static final List<String> ORDEN = List.of("SIN_LLEGAR", "DENTRO", "COMIENDO", "POR_LLEGAR", "SALIO",
            "INCIDENCIA", "DESCANSO", "FESTIVO", "SIN_TURNO");

    private final AlcanceService alcance;
    private final EmpleadoRepository empleadoRepository;
    private final JornadaService jornadas;
    private final AlertaService alertas;
    private final ZonaHorariaService zonas;

    public EnVivoDto enVivo(Long sucursalId) {
        Instant ahora = Instant.now();
        ZoneId zonaEmpresa = zonas.deEmpresa(TenantContext.require());
        LocalDate hoyEmpresa = ahora.atZone(zonaEmpresa).toLocalDate();
        Map<Long, Integer> extraPrevia = jornadas.extraSemanaAntesDe(hoyEmpresa);
        LftParametro lft = jornadas.lft(hoyEmpresa);
        int tope = ResumenSemana.minutos(lft.getExtraMaxSemanal());

        List<EnVivoEmpleadoDto> lista = new ArrayList<>();
        int dentro = 0, salieron = 0, porLlegar = 0, sinLlegar = 0, conIncidencia = 0, retardos = 0;
        for (Empleado e : alcance.filtrar(empleadoRepository.activos(sucursalId == null ? 0L : sucursalId),
                Empleado::getEmpleadoId)) {
            JornadaService.Dia d = jornadas.dia(e, ahora.atZone(zonas.deSucursal(e.getSucursalId())).toLocalDate());
            JornadaCalculator.Resultado r = jornadas.calcular(e, d, ahora);
            // Un turno nocturno que empezó ayer y sigue abierto también cuenta como "dentro".
            JornadaCalculator.Resultado ayer = jornadas.calcular(e, jornadas.dia(e, d.fecha().minusDays(1)), ahora);
            boolean estaDentro = (r != null && r.dentro()) || (ayer != null && ayer.dentro());

            String estado;
            String incidencia = null;
            if (estaDentro) {
                estado = "DENTRO";
                dentro++;
            } else if (r != null && r.comiendo()) {
                // Salió a comer: sigue en su jornada (cuenta con los de dentro).
                estado = "COMIENDO";
                dentro++;
            } else if (r != null && r.entrada() != null) {
                estado = "SALIO";
                salieron++;
            } else if (d.laborable() && d.incidencia() != null) {
                estado = "INCIDENCIA";
                incidencia = jornadas.nombreTipo(d.incidencia());
                conIncidencia++;
            } else if (d.laborable()) {
                Turno t = d.turno();
                // Por semana no hay hora de llegada: se queda en "por llegar" todo el día.
                LocalTime limiteEntrada = t.limiteEntrada();
                if (limiteEntrada != null && LocalDateTime.ofInstant(ahora, d.zona()).isAfter(d.fecha().atTime(limiteEntrada))) {
                    estado = "SIN_LLEGAR";
                    sinLlegar++;
                } else {
                    estado = "POR_LLEGAR";
                    porLlegar++;
                }
            } else {
                estado = d.turno() == null ? "SIN_TURNO" : d.festivo() ? "FESTIVO" : "DESCANSO";
            }
            int retardo = r == null ? 0 : r.retardo();
            if (retardo > 0) {
                retardos++;
            }
            int extraSemana = extraPrevia.getOrDefault(e.getEmpleadoId(), 0) + (r == null ? 0 : r.extra());
            Turno t = d.turno();
            lista.add(new EnVivoEmpleadoDto(e.getEmpleadoId(), e.getNumeroEmpleado(), e.getNombreCompleto(), estado,
                    incidencia,
                    t == null ? null : t.horario(),
                    r == null || r.entrada() == null ? null : HORA.format(r.entrada().atZone(d.zona())),
                    r == null || r.salida() == null || r.dentro() ? null : HORA.format(r.salida().atZone(d.zona())),
                    r == null ? 0 : r.trabajados(), retardo, extraSemana, lft.getExtraMaxSemanal(),
                    tope == 0 ? 0 : (int) Math.round(extraSemana * 100.0 / tope),
                    r == null ? 0 : r.extra()));
        }
        lista.sort(Comparator.comparingInt((EnVivoEmpleadoDto x) -> ORDEN.indexOf(x.estado()))
                .thenComparing(EnVivoEmpleadoDto::nombre));
        return new EnVivoDto(hoyEmpresa, HORA.format(ahora.atZone(zonaEmpresa)), dentro, salieron, porLlegar,
                sinLlegar, conIncidencia, retardos, alertas.abiertas(), lista);
    }

}
