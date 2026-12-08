package mx.com.checador.reporte;

import mx.com.checador.fiscal.FiscalDtos;
import mx.com.checador.fiscal.FiscalService;
import com.lowagie.text.Chunk;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.ColumnText;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfWriter;
import lombok.RequiredArgsConstructor;
import mx.com.checador.security.AlcanceService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.acuerdo.AcuerdoVersionRepository;
import mx.com.checador.domain.acuerdo.EmpleadoAcuerdo;
import mx.com.checador.domain.acuerdo.EmpleadoAcuerdoRepository;
import mx.com.checador.domain.checada.*;
import mx.com.checador.domain.empleado.Empleado;
import mx.com.checador.domain.empleado.EmpleadoRepository;
import mx.com.checador.domain.incidencia.Incidencia;
import mx.com.checador.domain.organizacion.Empresa;
import mx.com.checador.domain.organizacion.EmpresaRepository;
import mx.com.checador.domain.organizacion.SucursalRepository;
import mx.com.checador.domain.organizacion.Sucursal;
import mx.com.checador.incidencia.IncidenciaService;
import mx.com.checador.incidencia.dto.IncidenciaDto;
import mx.com.checador.jornada.JornadaService;
import mx.com.checador.jornada.dto.JornadaDiaDto;
import mx.com.checador.jornada.dto.SemanaDto;
import mx.com.checador.kiosco.ZonaHorariaService;
import mx.com.checador.tenant.TenantContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Reportes descargables: asistencia (Excel), horas extra para nómina (Excel) y el registro
 * electrónico de la jornada de un empleado (PDF o Excel, art. 132 fr. XXXIV LFT).
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class ReporteService {

    private static final DateTimeFormatter DIA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DIA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter DIA_SEMANA = DateTimeFormatter.ofPattern("EEEE", new Locale("es", "MX"));
    private static final int MAX_DIAS = 93;
    private static final int MAX_SEMANAS = 16;

    private final FiscalService fiscal;
    private final AlcanceService alcance;
    private final JornadaService jornadas;
    private final IncidenciaService incidencias;
    private final EmpleadoRepository empleadoRepository;
    private final EmpresaRepository empresaRepository;
    private final SucursalRepository sucursalRepository;
    private final ChecadaRepository checadaRepository;
    private final ChecadaRevisionRepository revisionRepository;
    private final ChecadaCorreccionRepository correccionRepository;
    private final EmpleadoAcuerdoRepository firmaRepository;
    private final AcuerdoVersionRepository acuerdoRepository;
    private final ZonaHorariaService zonas;
    private final JdbcTemplate jdbcTemplate;

    public record Archivo(String nombre, String tipo, byte[] contenido) {
    }

    static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    static final String PDF = "application/pdf";

    /** Quién entra al reporte según la razón social y el registro patronal elegidos (además del alcance del usuario). */
    private Predicate<Long> filtro(Long razonSocialId, Long registroPatronalId) {
        Optional<Set<Long>> f = fiscal.filtro(razonSocialId, registroPatronalId);
        return f.isEmpty() ? id -> true : id -> f.get().contains(id);
    }

    private List<Empleado> empleados(Predicate<Long> ve) {
        return alcance.filtrar(empleadoRepository.activos(0), Empleado::getEmpleadoId).stream()
                .filter(e -> ve.test(e.getEmpleadoId())).toList();
    }

    private String titulo(Long razonSocialId, Long registroPatronalId) {
        return fiscal.encabezado(razonSocialId, registroPatronalId).orElse(empresa().getRazonSocial());
    }

    private static FiscalDtos.DatosFiscales fiscal(Map<Long, FiscalDtos.DatosFiscales> m, Empleado e) {
        return m.getOrDefault(e.getEmpleadoId(), FiscalDtos.DatosFiscales.VACIO);
    }

    // ------------------------------------------------------------------
    // Asistencia
    // ------------------------------------------------------------------

    public Archivo asistencia(LocalDate desde, LocalDate hasta) {
        return asistencia(desde, hasta, null, null);
    }

    /** Con razón social y/o registro patronal: solo su gente, y su nombre, RFC y registro en el encabezado. */
    public Archivo asistencia(LocalDate desde, LocalDate hasta, Long razonSocialId, Long registroPatronalId) {
        validarRango(desde, hasta, MAX_DIAS);
        Predicate<Long> ve = filtro(razonSocialId, registroPatronalId);
        Map<Long, FiscalDtos.DatosFiscales> fis = fiscal.todos();
        List<JornadaDiaDto> dias = jornadas.listar(desde, hasta, null).stream().filter(d -> ve.test(d.empleadoId())).toList();
        String periodo = "del " + DIA.format(desde) + " al " + DIA.format(hasta);

        try (Excel x = new Excel()) {
            Excel.Hoja resumen = x.hoja("Resumen", "Asistencia " + periodo + " · " + titulo(razonSocialId, registroPatronalId),
                    new String[]{"No.", "Empleado", "Días trabajados", "Faltas", "Días con incidencia", "Días sin salida",
                            "Retardos", "Minutos de retardo", "Horas trabajadas", "Horas ordinarias", "Horas extra",
                            "Horas en descanso o festivo", "Domingos trabajados",
                            "Razón social", "Registro patronal", "NSS", "CURP", "RFC"},
                    new int[]{8, 34, 11, 9, 12, 10, 10, 11, 11, 11, 10, 13, 11, 30, 14, 13, 20, 15});
            Map<Long, List<JornadaDiaDto>> porEmpleado = dias.stream()
                    .collect(Collectors.groupingBy(JornadaDiaDto::empleadoId, LinkedHashMap::new, Collectors.toList()));
            for (Empleado e : empleados(ve)) {
                List<JornadaDiaDto> lista = porEmpleado.getOrDefault(e.getEmpleadoId(), List.of());
                resumen.fila(e.getNumeroEmpleado(), e.getNombreCompleto(),
                        cuenta(lista, "COMPLETA", "EN_CURSO", "SIN_SALIDA", "DESCANSO_TRABAJADO", "FESTIVO_TRABAJADO", "SIN_TURNO"),
                        cuenta(lista, "FALTA"), cuenta(lista, "INCIDENCIA"), cuenta(lista, "SIN_SALIDA"),
                        (int) lista.stream().filter(d -> d.minutosRetardo() > 0).count(),
                        lista.stream().mapToInt(JornadaDiaDto::minutosRetardo).sum(),
                        horas(lista.stream().mapToInt(JornadaDiaDto::minutosTrabajados).sum()),
                        horas(lista.stream().mapToInt(JornadaDiaDto::minutosOrdinarios).sum()),
                        horas(lista.stream().mapToInt(JornadaDiaDto::minutosExtra).sum()),
                        horas(lista.stream().mapToInt(JornadaDiaDto::minutosDescansoTrabajado).sum()),
                        domingos(lista).size(),
                        fiscal(fis, e).razonSocial(), fiscal(fis, e).registroPatronal(), fiscal(fis, e).nss(),
                        fiscal(fis, e).curp(), fiscal(fis, e).rfc());
            }
            resumen.nota("Horas extra: lo trabajado después de la jornada del turno (desde 15 min). "
                    + "Faltas: días laborables cerrados sin checadas ni incidencia aprobada.");

            Excel.Hoja detalle = x.hoja("Detalle por día", null,
                    new String[]{"Fecha", "Día", "No.", "Empleado", "Estado", "Turno", "Jornada", "Entrada", "Salida",
                            "Horas trabajadas", "Horas extra", "Retardo (min)", "Salida anticipada (min)", "Comida (min)",
                            "Salida a comer", "Regreso de comida", "Comida de más (min)", "Comida no checada"},
                    new int[]{11, 10, 8, 30, 20, 24, 10, 9, 9, 11, 10, 10, 12, 10, 10, 10, 11, 10});
            for (JornadaDiaDto d : dias) {
                detalle.fila(d.fecha(), DIA_SEMANA.format(d.fecha()), d.numeroEmpleado(), d.nombre(), estado(d), d.turno(),
                        d.tipoJornada() == null ? null : mx.com.checador.domain.horario.TipoJornada.valueOf(d.tipoJornada()).etiqueta(),
                        d.entrada(), d.salida(),
                        horas(d.minutosTrabajados()), horas(d.minutosExtra()), d.minutosRetardo(),
                        d.minutosSalidaAnticipada(), d.minutosComida(), d.comidaInicio(), d.comidaFin(),
                        d.minutosComidaExceso() == 0 ? null : d.minutosComidaExceso(), d.comidaNoChecada() ? "Sí" : null);
            }

            Excel.Hoja inc = x.hoja("Incidencias", null,
                    new String[]{"No.", "Empleado", "Tipo", "Con goce", "Desde", "Hasta", "Días laborables", "Folio", "Motivo"},
                    new int[]{8, 30, 24, 9, 11, 11, 10, 14, 50});
            for (IncidenciaDto i : incidencias.listar(Incidencia.Estado.APROBADA, desde, hasta, null)) {
                if (!ve.test(i.empleadoId())) {
                    continue;
                }
                inc.fila(i.numeroEmpleado(), i.nombre(), i.tipo(), i.conGoce() ? "Sí" : "No", i.fechaInicio(),
                        i.fechaFin(), i.diasLaborables(), i.folio(), i.motivo());
            }
            return new Archivo("asistencia_" + desde + "_" + hasta + ".xlsx", XLSX, x.bytes());
        }
    }

    // ------------------------------------------------------------------
    // Horas extra (base de la prenómina)
    // ------------------------------------------------------------------

    public Archivo horasExtra(LocalDate desde, LocalDate hasta) {
        return horasExtra(desde, hasta, null, null);
    }

    public Archivo horasExtra(LocalDate desde, LocalDate hasta, Long razonSocialId, Long registroPatronalId) {
        Predicate<Long> ve = filtro(razonSocialId, registroPatronalId);
        LocalDate lunes = desde.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate ultimoLunes = hasta.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        validarRango(lunes, ultimoLunes, MAX_SEMANAS * 7);

        try (Excel x = new Excel()) {
            Excel.Hoja h = x.hoja("Horas extra", "Horas extra por semana · " + titulo(razonSocialId, registroPatronalId),
                    new String[]{"Semana del", "Al", "No.", "Empleado", "Horas extra", "Al doble (art. 67)",
                            "Al triple (art. 68)", "Fuera de ley", "Días con extra", "Tope semanal (h)", "% del tope",
                            "Horas en descanso o festivo", "A pagar al doble", "A pagar al triple", "Por aprobar",
                            "No autorizadas"},
                    new int[]{11, 11, 8, 30, 10, 11, 11, 10, 10, 11, 9, 13, 11, 11, 10, 10});
            Set<String> limites = new LinkedHashSet<>();
            for (LocalDate l = lunes; !l.isAfter(ultimoLunes); l = l.plusWeeks(1)) {
                for (SemanaDto s : jornadas.semana(l, null)) {
                    if (!ve.test(s.empleadoId())) {
                        continue;
                    }
                    h.fila(s.lunes(), s.domingo(), s.numeroEmpleado(), s.nombre(), horas(s.minutosExtra()),
                            horas(s.minutosExtraDobles()), horas(s.minutosExtraTriples()), horas(s.minutosExtraFueraDeLey()),
                            s.diasConExtra(), s.limites().extraMaxSemanal(), s.porcentajeTopeExtra(),
                            horas(s.minutosDescansoTrabajado()), horas(s.minutosExtraPagarDobles()),
                            horas(s.minutosExtraPagarTriples()), horas(s.minutosExtraPorAprobar()),
                            horas(s.minutosExtraNoAutorizada()));
                    limites.add("Desde " + DIA.format(s.limites().vigenteDesde()) + ": jornada máxima "
                            + s.limites().jornadaMaxSemanal().stripTrailingZeros().toPlainString() + " h/semana; extra al doble hasta "
                            + s.limites().extraMaxSemanal().stripTrailingZeros().toPlainString() + " h/semana ("
                            + s.limites().extraMaxHorasDia().stripTrailingZeros().toPlainString() + " h/día, "
                            + s.limites().extraMaxDiasSemana() + " días); al triple hasta "
                            + s.limites().excedenteMaxSemanal().stripTrailingZeros().toPlainString() + " h más.");
                }
            }
            h.nota("Límites aplicados (reforma a la LFT, DOF 01/05/2026):");
            limites.forEach(h::nota);
            h.nota("El descanso o festivo trabajado se paga aparte (arts. 73 y 75 LFT): no está incluido en las horas extra.");
            h.nota("Horas extra: el tiempo extra real del registro. A pagar: lo que va a nómina (si la empresa pide "
                    + "aprobación, solo lo aprobado). Por aprobar y no autorizadas: no se incluyen en lo que se paga.");
            return new Archivo("horas-extra_" + lunes + "_" + ultimoLunes.plusDays(6) + ".xlsx", XLSX, x.bytes());
        }
    }

    // ------------------------------------------------------------------
    // Concentrado para nómina
    // ------------------------------------------------------------------

    /**
     * Un renglón por empleado con lo que se captura en la nómina del periodo. Las horas extra al doble y al
     * triple se calculan por semana (lunes a domingo, arts. 66-68): entran las semanas que cierran dentro del periodo.
     */
    public Archivo concentradoNomina(LocalDate desde, LocalDate hasta) {
        return concentradoNomina(desde, hasta, null, null);
    }

    public Archivo concentradoNomina(LocalDate desde, LocalDate hasta, Long razonSocialId, Long registroPatronalId) {
        validarRango(desde, hasta, MAX_DIAS);
        Predicate<Long> ve = filtro(razonSocialId, registroPatronalId);
        Map<Long, FiscalDtos.DatosFiscales> fis = fiscal.todos();
        List<JornadaDiaDto> dias = jornadas.listar(desde, hasta, null).stream().filter(d -> ve.test(d.empleadoId())).toList();
        Map<Long, List<JornadaDiaDto>> porEmpleado = dias.stream()
                .collect(Collectors.groupingBy(JornadaDiaDto::empleadoId, LinkedHashMap::new, Collectors.toList()));

        // Semanas que cierran (domingo) dentro del periodo.
        Map<Long, int[]> extras = new HashMap<>();
        LocalDate primerDomingo = desde.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
        List<String> semanas = new ArrayList<>();
        for (LocalDate dom = primerDomingo; !dom.isAfter(hasta); dom = dom.plusWeeks(1)) {
            semanas.add(DIA.format(dom.minusDays(6)) + "–" + DIA.format(dom));
            for (SemanaDto sem : jornadas.semana(dom.minusDays(6), null)) {
                int[] t = extras.computeIfAbsent(sem.empleadoId(), k -> new int[5]);
                t[0] += sem.minutosExtraPagarDobles();
                t[1] += sem.minutosExtraPagarTriples();
                t[2] += sem.minutosExtraFueraDeLey();
                t[3] += sem.minutosExtraPorAprobar();
                t[4] += sem.minutosExtraNoAutorizada();
            }
        }
        String periodo = "del " + DIA.format(desde) + " al " + DIA.format(hasta);

        try (Excel x = new Excel()) {
            Excel.Hoja h = x.hoja("Concentrado", "Concentrado para nómina " + periodo + " · " + titulo(razonSocialId, registroPatronalId),
                    new String[]{"No.", "Empleado", "Jornada", "Días trabajados", "Faltas", "Retardos", "Minutos de retardo",
                            "Días sin salida", "Horas trabajadas", "Horas ordinarias", "Extra al doble (h)",
                            "Extra al triple (h)", "Fuera de ley (h)", "Domingos trabajados", "Horas en domingo",
                            "Descanso trabajado (días)", "Festivo trabajado (días)", "Días con incidencia", "Detalle de incidencias",
                            "Razón social", "RFC patrón", "Registro patronal", "NSS", "CURP", "RFC",
                            "Extra por aprobar (h, no incluida)", "Extra no autorizada (h)"},
                    new int[]{8, 32, 10, 10, 8, 9, 10, 9, 10, 10, 10, 10, 10, 10, 10, 11, 11, 11, 40, 30, 15, 14, 13, 20, 15, 13, 12});
            int porAprobarTotal = 0;
            for (Empleado e : empleados(ve)) {
                List<JornadaDiaDto> lista = porEmpleado.getOrDefault(e.getEmpleadoId(), List.of());
                int[] t = extras.getOrDefault(e.getEmpleadoId(), new int[5]);
                porAprobarTotal += t[3];
                String detalle = lista.stream()
                        .filter(d -> "INCIDENCIA".equals(d.estado()))
                        .collect(Collectors.groupingBy(d -> d.incidencia() == null ? "Incidencia" : d.incidencia(),
                                TreeMap::new, Collectors.counting()))
                        .entrySet().stream()
                        .map(en -> en.getKey() + ": " + en.getValue() + (en.getValue() == 1 ? " día" : " días"))
                        .collect(Collectors.joining(", "));
                h.fila(e.getNumeroEmpleado(), e.getNombreCompleto(), tipoJornada(lista),
                        cuenta(lista, "COMPLETA", "EN_CURSO", "SIN_SALIDA", "DESCANSO_TRABAJADO", "FESTIVO_TRABAJADO", "SIN_TURNO"),
                        cuenta(lista, "FALTA"),
                        (int) lista.stream().filter(d -> d.minutosRetardo() > 0).count(),
                        lista.stream().mapToInt(JornadaDiaDto::minutosRetardo).sum(),
                        cuenta(lista, "SIN_SALIDA"),
                        horas(lista.stream().mapToInt(JornadaDiaDto::minutosTrabajados).sum()),
                        horas(lista.stream().mapToInt(JornadaDiaDto::minutosOrdinarios).sum()),
                        horas(t[0]), horas(t[1]), horas(t[2]),
                        domingos(lista).size(), horas(domingos(lista).stream().mapToInt(JornadaDiaDto::minutosTrabajados).sum()),
                        cuenta(lista, "DESCANSO_TRABAJADO"), cuenta(lista, "FESTIVO_TRABAJADO"),
                        cuenta(lista, "INCIDENCIA"), detalle,
                        fiscal(fis, e).razonSocial(), fiscal(fis, e).rfcPatron(), fiscal(fis, e).registroPatronal(),
                        fiscal(fis, e).nss(), fiscal(fis, e).curp(), fiscal(fis, e).rfc(),
                        t[3] == 0 ? null : horas(t[3]), t[4] == 0 ? null : horas(t[4]));
            }
            if (porAprobarTotal > 0) {
                h.nota("Atención: " + horas(porAprobarTotal) + " h de extra siguen por aprobar y NO están incluidas. "
                        + "Revísalas en Jornadas → Extra por aprobar y vuelve a descargar.");
            }
            h.nota(semanas.isEmpty()
                    ? "Horas extra: ninguna semana (lunes a domingo) cierra dentro del periodo; van en el siguiente."
                    : "Horas extra de las semanas que cierran en el periodo: " + String.join(", ", semanas) + ".");
            h.nota("Faltas: días laborables cerrados sin checadas ni incidencia aprobada. "
                    + "Días sin salida: revísalos antes de cerrar la nómina.");
            h.nota("Domingos trabajados: llevan una prima de al menos 25% sobre el salario del día (art. 71 LFT). "
                    + "Un turno que entra el sábado en la noche cuenta en sábado.");
            h.nota("Jornada: el tipo del turno según su horario (art. 60 LFT); el tiempo extra empieza al pasar "
                    + "el máximo del día de ese tipo (8 h diurna, 7 nocturna, 7.5 mixta) o el del turno, lo que sea menor.");
            h.nota("El descanso y el festivo trabajados se pagan aparte (arts. 73 y 75 LFT).");
            return new Archivo("concentrado-nomina_" + desde + "_" + hasta + ".xlsx", XLSX, x.bytes());
        }
    }

    // ------------------------------------------------------------------
    // Checadas del periodo (todas, con su estado)
    // ------------------------------------------------------------------

    public Archivo checadas(LocalDate desde, LocalDate hasta) {
        validarRango(desde, hasta, MAX_DIAS);
        Empresa emp = empresa();
        ZoneId zona = zonas.deEmpresa(emp.getEmpresaId());
        Instant ini = desde.atStartOfDay(zona).toInstant();
        Instant fin = hasta.plusDays(1).atStartOfDay(zona).toInstant();
        List<Map<String, Object>> filas = jdbcTemplate.queryForList("""
                SELECT c.empleado_id, c.folio, c.tipo, c.metodo, c.sin_conexion, c.requiere_revision, c.motivo_revision,
                       e.numero_empleado,
                       concat_ws(' ', e.nombre, e.apellido_paterno, e.apellido_materno) AS empleado,
                       s.nombre AS sucursal,
                       to_char(c.ts_checada AT TIME ZONE coalesce(s.zona_horaria, ?), 'DD/MM/YYYY') AS fecha,
                       to_char(c.ts_checada AT TIME ZONE coalesce(s.zona_horaria, ?), 'HH24:MI:SS') AS hora,
                       CASE d.tipo WHEN 'PERSONAL' THEN 'Celular personal'
                                   WHEN 'CUADRILLA' THEN coalesce(d.nombre, d.codigo) || ' (cuadrilla)'
                                   ELSE coalesce(d.nombre, d.codigo) END AS dispositivo,
                       CASE WHEN ub.checada_id IS NULL THEN NULL
                            ELSE concat_ws(' · ', ub.direccion, ub.latitud || ', ' || ub.longitud,
                                           CASE WHEN ub.precision_m IS NOT NULL THEN '±' || round(ub.precision_m) || ' m' END)
                       END AS ubicacion,
                       r.estado AS revision,
                       EXISTS (SELECT 1 FROM checada_correccion a
                               WHERE a.tipo = 'ANULACION' AND a.estado = 'APROBADA' AND a.checada_id = c.checada_id) AS anulada,
                       cc.motivo AS motivo_correccion,
                       coalesce(u.nombre_mostrado, u.correo) AS corrigio,
                       (SELECT o.folio FROM checada o WHERE o.checada_id = cc.reemplaza_checada_id) AS reemplaza,
                       ce.de_acuerdo
                FROM checada c
                JOIN empleado e ON e.empleado_id = c.empleado_id
                JOIN sucursal s ON s.sucursal_id = c.sucursal_id
                LEFT JOIN dispositivo d ON d.dispositivo_id = c.dispositivo_id
                LEFT JOIN checada_ubicacion ub ON ub.checada_id = c.checada_id
                LEFT JOIN checada_revision r ON r.checada_id = c.checada_id
                LEFT JOIN checada_correccion cc ON cc.checada_correccion_id = c.correccion_id
                LEFT JOIN usuario u ON u.usuario_id = cc.solicitado_por
                LEFT JOIN correccion_enterado ce ON ce.checada_correccion_id = cc.checada_correccion_id
                WHERE c.ts_checada >= ? AND c.ts_checada < ?
                ORDER BY c.ts_checada, e.numero_empleado
                """, zona.getId(), zona.getId(), java.sql.Timestamp.from(ini), java.sql.Timestamp.from(fin));
        filas = alcance.filtrar(filas, f -> ((Number) f.get("empleado_id")).longValue());

        try (Excel x = new Excel()) {
            Excel.Hoja h = x.hoja("Checadas", "Checadas del " + DIA.format(desde) + " al " + DIA.format(hasta)
                            + " · " + emp.getRazonSocial(),
                    new String[]{"Fecha", "Hora", "No.", "Empleado", "Tipo", "Método", "Sucursal", "Dispositivo",
                            "Ubicación", "Estado", "Folio", "Reemplaza a", "Corrigió", "Motivo", "Trabajador"},
                    new int[]{11, 9, 8, 30, 9, 11, 18, 16, 36, 14, 12, 12, 24, 40, 18});
            for (Map<String, Object> f : filas) {
                String estado;
                if (Boolean.TRUE.equals(f.get("anulada"))) {
                    estado = "Anulada";
                } else if ("RECHAZADA".equals(f.get("revision"))) {
                    estado = "Rechazada";
                } else if (Boolean.TRUE.equals(f.get("requiere_revision")) && f.get("revision") == null) {
                    estado = "Por revisar";
                } else {
                    estado = "Válida";
                }
                MetodoRegistro m = MetodoRegistro.valueOf((String) f.get("metodo"));
                String motivo = f.get("motivo_correccion") != null ? (String) f.get("motivo_correccion")
                        : (String) f.get("motivo_revision");
                h.fila(f.get("fecha"), f.get("hora"), f.get("numero_empleado"), f.get("empleado"),
                        "ENTRADA".equals(f.get("tipo")) ? "Entrada" : "Salida",
                        metodo(m) + (Boolean.TRUE.equals(f.get("sin_conexion")) ? " (sin red)" : ""),
                        f.get("sucursal"), f.get("dispositivo"), f.get("ubicacion"), estado, f.get("folio"), f.get("reemplaza"),
                        f.get("corrigio"), motivo,
                        f.get("de_acuerdo") == null ? null : Boolean.TRUE.equals(f.get("de_acuerdo")) ? "De acuerdo" : "No está de acuerdo");
            }
            h.nota("Las checadas nunca se borran: una hora corregida aparece como Anulada y la nueva como Corrección.");
            return new Archivo("checadas_" + desde + "_" + hasta + ".xlsx", XLSX, x.bytes());
        }
    }

    // ------------------------------------------------------------------
    // Registro electrónico de la jornada (art. 132 fr. XXXIV)
    // ------------------------------------------------------------------

    /** Lo que lleva el registro: todas las checadas (también anuladas o rechazadas, con su estado) y la jornada. */
    private record Registro(Empresa empresa, Empleado empleado, String sucursal, ZoneId zona, LocalDate desde,
                            LocalDate hasta, String acuerdo, String cadena, List<String[]> checadas,
                            List<JornadaDiaDto> dias, String generado,
                            /* Solo en el expediente (null en el registro normal): */
                            List<String[]> correcciones, List<String[]> incidencias, String baja) {

        boolean expediente() {
            return correcciones != null;
        }
    }

    public Archivo registroJornada(Long empleadoId, LocalDate desde, LocalDate hasta, String formato) {
        validarRango(desde, hasta, MAX_DIAS);
        Registro r = registro(empleadoId, desde, hasta, false);
        String base = "registro-jornada_" + r.empleado().getNumeroEmpleado() + "_" + desde + "_" + hasta;
        return "xlsx".equalsIgnoreCase(formato)
                ? new Archivo(base + ".xlsx", XLSX, registroExcel(r))
                : new Archivo(base + ".pdf", PDF, registroPdf(r));
    }

    /**
     * Expediente de jornada: todo lo de una persona desde su ingreso hasta su baja (o hoy), en un PDF.
     * Pensado para una baja, una inspección o un juicio (arts. 784, 804 y 805 LFT).
     */
    public Archivo expediente(Long empleadoId) {
        Empleado e = empleadoRepository.findById(empleadoId)
                .orElseThrow(() -> BusinessException.notFound("El empleado no existe."));
        LocalDate hoy = LocalDate.now(zonas.deSucursal(e.getSucursalId()));
        LocalDate hasta = e.getFechaBaja() != null && e.getFechaBaja().isBefore(hoy) ? e.getFechaBaja() : hoy;
        LocalDate desde = e.getFechaIngreso().isAfter(hasta) ? hasta : e.getFechaIngreso();
        Registro r = registro(empleadoId, desde, hasta, true);
        return new Archivo("expediente-jornada_" + e.getNumeroEmpleado() + ".pdf", PDF, registroPdf(r));
    }

    private Registro registro(Long empleadoId, LocalDate desde, LocalDate hasta, boolean expediente) {
        Empleado e = empleadoRepository.findById(empleadoId)
                .orElseThrow(() -> BusinessException.notFound("El empleado no existe."));
        ZoneId zona = zonas.deSucursal(e.getSucursalId());
        String sucursal = sucursalRepository.findById(e.getSucursalId()).map(Sucursal::getNombre).orElse("");

        Instant ini = desde.atStartOfDay(zona).toInstant();
        Instant fin = hasta.plusDays(1).atStartOfDay(zona).toInstant();
        List<Checada> checadas = new ArrayList<>(checadaRepository.enRango(ini, fin, e.getEmpleadoId()));
        checadas.sort(Comparator.comparing(Checada::getTsChecada).thenComparing(Checada::getFolioNum));
        List<Long> ids = checadas.stream().map(Checada::getChecadaId).toList();
        Set<Long> anuladas = ids.isEmpty() ? Set.of() : new HashSet<>(correccionRepository.anuladasEntre(ids));
        Map<Long, ChecadaRevision.Estado> revisiones = ids.isEmpty() ? Map.of()
                : revisionRepository.deChecadas(ids).stream()
                .collect(Collectors.toMap(ChecadaRevision::getChecadaId, ChecadaRevision::getEstado));

        List<String[]> filas = new ArrayList<>();
        for (Checada c : checadas) {
            ZonedDateTime local = c.getTsChecada().atZone(zona);
            String estado;
            if (anuladas.contains(c.getChecadaId())) {
                estado = "Anulada por corrección";
            } else if (revisiones.get(c.getChecadaId()) == ChecadaRevision.Estado.RECHAZADA) {
                estado = "Rechazada por RH";
            } else if (Boolean.TRUE.equals(c.getRequiereRevision()) && !revisiones.containsKey(c.getChecadaId())) {
                estado = "Válida, por revisar";
            } else if (c.getMetodo() == MetodoRegistro.CORRECCION) {
                estado = "Válida (alta por corrección)";
            } else {
                estado = "Válida";
            }
            filas.add(new String[]{c.getFolio(), DIA.format(local), HORA.format(local),
                    c.getTipo() == TipoChecada.ENTRADA ? "Entrada" : "Salida", metodo(c.getMetodo()),
                    Boolean.TRUE.equals(c.getSinConexion()) ? "Sí" : "No", estado, c.getHash()});
        }

        String acuerdo = firmaRepository.deEmpleado(e.getEmpleadoId()).stream()
                .max(Comparator.comparing(EmpleadoAcuerdo::getFirmadoEn))
                .map(f -> "Versión " + acuerdoRepository.findById(f.getAcuerdoVersionId())
                        .map(a -> a.getVersion()).orElse("?") + ", firmado el "
                        + DIA_HORA.format(f.getFirmadoEn().atZone(zona)) + " (checa con "
                        + (f.getMetodoElegido() == null ? "—" : f.getMetodoElegido().name().equals("FACIAL") ? "rostro" : "PIN")
                        + ")")
                .orElse("Sin firma registrada");

        String cadena = jdbcTemplate.queryForObject(
                "SELECT total, integra, primer_folio_invalido FROM checada_verificar_cadena()",
                (rs, i) -> rs.getBoolean("integra")
                        ? "Íntegra: " + rs.getLong("total") + " checadas de la empresa verificadas"
                        : "ALTERADA a partir del folio " + rs.getLong("primer_folio_invalido"));

        if (!expediente) {
            return new Registro(empresa(), e, sucursal, zona, desde, hasta, acuerdo, cadena, filas,
                    jornadas.listar(desde, hasta, e.getEmpleadoId()),
                    DIA_HORA.format(ZonedDateTime.now(zona)), null, null, null);
        }

        List<String[]> correcciones = jdbcTemplate.query("""
                SELECT cc.creado_en, cc.tipo, cc.estado, cc.tipo_checada, cc.ts_propuesto, cc.motivo,
                       cc.comentario_resolucion, a.folio AS anulada, r.folio AS reemplaza, g.folio AS generada,
                       coalesce(us.nombre_mostrado, us.correo) AS pidio, coalesce(ur.nombre_mostrado, ur.correo) AS resolvio,
                       ce.de_acuerdo, ce.respondido_en, ce.aclaracion
                FROM checada_correccion cc
                LEFT JOIN correccion_enterado ce ON ce.checada_correccion_id = cc.checada_correccion_id
                LEFT JOIN checada a ON a.checada_id = cc.checada_id
                LEFT JOIN checada r ON r.checada_id = cc.reemplaza_checada_id
                LEFT JOIN checada g ON g.correccion_id = cc.checada_correccion_id
                LEFT JOIN usuario us ON us.usuario_id = cc.solicitado_por
                LEFT JOIN usuario ur ON ur.usuario_id = cc.resuelto_por
                WHERE cc.empleado_id = ?
                ORDER BY cc.creado_en, cc.checada_correccion_id
                """, (rs, i) -> {
            String que;
            if ("ANULACION".equals(rs.getString("tipo"))) {
                que = "Anular " + rs.getString("anulada");
            } else {
                String hora = DIA_HORA.format(rs.getTimestamp("ts_propuesto").toInstant().atZone(zona));
                String tipo = "ENTRADA".equals(rs.getString("tipo_checada")) ? "entrada" : "salida";
                que = (rs.getString("reemplaza") != null ? "Cambiar " + rs.getString("reemplaza") + " a " : "Alta de " + tipo + " ")
                        + hora + (rs.getString("generada") != null ? " → " + rs.getString("generada") : "");
            }
            String estado = switch (rs.getString("estado")) {
                case "APROBADA" -> "Aprobada";
                case "RECHAZADA" -> "Rechazada";
                default -> "Pendiente";
            };
            String resolvio = rs.getString("resolvio") == null ? "—" : rs.getString("resolvio")
                    + (rs.getString("comentario_resolucion") == null ? "" : " (" + rs.getString("comentario_resolucion") + ")");
            String trabajador = rs.getObject("de_acuerdo") == null ? "—"
                    : (rs.getBoolean("de_acuerdo") ? "De acuerdo" : "No está de acuerdo")
                    + " (" + DIA_HORA.format(rs.getTimestamp("respondido_en").toInstant().atZone(zona)) + ")"
                    + (rs.getString("aclaracion") == null ? "" : ". Aclaración: " + rs.getString("aclaracion"));
            return new String[]{DIA_HORA.format(rs.getTimestamp("creado_en").toInstant().atZone(zona)), que,
                    rs.getString("motivo"), Objects.toString(rs.getString("pidio"), "—"), estado, resolvio, trabajador};
        }, e.getEmpleadoId());

        List<String[]> incidenciasEmp = new ArrayList<>();
        for (IncidenciaDto i : incidencias.listar(null, desde, hasta, e.getEmpleadoId())) {
            incidenciasEmp.add(new String[]{i.folio(), i.tipo(), DIA.format(i.fechaInicio()) + " al " + DIA.format(i.fechaFin()),
                    String.valueOf(i.diasLaborables()), i.conGoce() ? "Sí" : "No", estadoIncidencia(i.estado())});
        }

        String baja = e.getFechaBaja() == null ? null
                : DIA.format(e.getFechaBaja()) + ". Este registro se conserva al menos hasta el "
                + DIA.format(e.getFechaBaja().plusYears(1)) + " (art. 804 LFT).";

        return new Registro(empresa(), e, sucursal, zona, desde, hasta, acuerdo, cadena, filas,
                jornadas.historial(e.getEmpleadoId(), desde, hasta),
                DIA_HORA.format(ZonedDateTime.now(zona)), correcciones, incidenciasEmp, baja);
    }

    private byte[] registroPdf(Registro r) {
        try {
            return generarPdf(r);
        } catch (DocumentException e) {
            throw new IllegalStateException("No se pudo generar el PDF del registro", e);
        }
    }

    private byte[] generarPdf(Registro r) throws DocumentException {
        Document doc = new Document(PageSize.LETTER, 36, 36, 40, 44);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfWriter writer = PdfWriter.getInstance(doc, out);
        Font titulo = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 13);
        Font sub = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10);
        Font normal = FontFactory.getFont(FontFactory.HELVETICA, 8.5f);
        Font chica = FontFactory.getFont(FontFactory.HELVETICA, 7f, new Color(90, 90, 90));
        Font mono = FontFactory.getFont(FontFactory.COURIER, 6.5f);
        writer.setPageEvent(new PdfPageEventHelper() {
            @Override
            public void onEndPage(PdfWriter w, Document d) {
                ColumnText.showTextAligned(w.getDirectContent(), Element.ALIGN_LEFT,
                        new Phrase(r.empleado().getNumeroEmpleado() + " · " + r.empleado().getNombreCompleto()
                                + " · " + DIA.format(r.desde()) + " al " + DIA.format(r.hasta()), chica),
                        d.left(), d.bottom() - 18, 0);
                ColumnText.showTextAligned(w.getDirectContent(), Element.ALIGN_RIGHT,
                        new Phrase("Página " + w.getPageNumber(), chica), d.right(), d.bottom() - 18, 0);
            }
        });
        doc.open();

        doc.add(new Paragraph(r.expediente() ? "Expediente de jornada de trabajo" : "Registro electrónico de la jornada de trabajo", titulo));
        doc.add(new Paragraph(r.expediente()
                ? "Registro electrónico de la jornada (art. 132 fr. XXXIV LFT) desde el ingreso; conservación conforme al art. 804"
                : "Artículo 132, fracción XXXIV, de la Ley Federal del Trabajo", chica));
        doc.add(Chunk.NEWLINE);

        PdfPTable datos = new PdfPTable(new float[]{1.3f, 4f});
        datos.setWidthPercentage(100);
        String rfc = r.empresa().getRfc() == null ? "" : " · RFC " + r.empresa().getRfc();
        dato(datos, "Patrón", r.empresa().getRazonSocial() + rfc, sub, normal);
        dato(datos, "Trabajador", "No. " + r.empleado().getNumeroEmpleado() + " · " + r.empleado().getNombreCompleto(), sub, normal);
        dato(datos, "Centro de trabajo", r.sucursal() + " (" + r.zona().getId() + ")", sub, normal);
        dato(datos, "Fecha de ingreso", DIA.format(r.empleado().getFechaIngreso()), sub, normal);
        if (r.baja() != null) {
            dato(datos, "Fecha de baja", r.baja(), sub, normal);
        }
        dato(datos, "Periodo", DIA.format(r.desde()) + " al " + DIA.format(r.hasta()), sub, normal);
        dato(datos, "Acuerdo de registro", r.acuerdo(), sub, normal);
        dato(datos, "Integridad del registro", r.cadena(), sub, normal);
        dato(datos, "Generado", r.generado(), sub, normal);
        doc.add(datos);

        doc.add(new Paragraph("Checadas", sub));
        PdfPTable t = tabla(new float[]{1.1f, 1.2f, 1f, 0.9f, 1f, 0.8f, 2f, 2.6f},
                new String[]{"Folio", "Fecha", "Hora", "Tipo", "Método", "Sin conexión", "Estado", "Huella SHA-256"}, sub);
        if (r.checadas().isEmpty()) {
            PdfPCell vacio = new PdfPCell(new Phrase("Sin checadas en el periodo.", normal));
            vacio.setColspan(8);
            t.addCell(vacio);
        }
        for (String[] f : r.checadas()) {
            for (int i = 0; i < 7; i++) {
                t.addCell(new Phrase(f[i], normal));
            }
            t.addCell(new Phrase(f[7], mono));
        }
        doc.add(t);

        doc.add(new Paragraph("Jornada por día", sub));
        PdfPTable j = tabla(new float[]{1.2f, 2.2f, 0.9f, 0.9f, 1f, 0.9f, 0.9f},
                new String[]{"Fecha", "Estado", "Entrada", "Salida", "Trabajado", "Extra", "Retardo"}, sub);
        int trab = 0, extra = 0, faltas = 0;
        for (JornadaDiaDto d : r.dias()) {
            j.addCell(new Phrase(DIA.format(d.fecha()), normal));
            j.addCell(new Phrase(estado(d), normal));
            j.addCell(new Phrase(Objects.toString(d.entrada(), "—"), normal));
            j.addCell(new Phrase(Objects.toString(d.salida(), "—"), normal));
            j.addCell(new Phrase(hm(d.minutosTrabajados()), normal));
            j.addCell(new Phrase(d.minutosExtra() == 0 ? "—" : hm(d.minutosExtra()), normal));
            j.addCell(new Phrase(d.minutosRetardo() == 0 ? "—" : duracion(d.minutosRetardo()), normal));
            trab += d.minutosTrabajados();
            extra += d.minutosExtra();
            if ("FALTA".equals(d.estado())) {
                faltas++;
            }
        }
        doc.add(j);
        doc.add(new Paragraph("Total trabajado: " + hm(trab) + " h · Tiempo extra: " + hm(extra) + " h · Faltas: " + faltas, sub));
        doc.add(Chunk.NEWLINE);

        if (r.expediente()) {
            doc.add(new Paragraph("Correcciones", sub));
            PdfPTable c = tabla(new float[]{1.2f, 2.2f, 2.2f, 1.4f, 0.9f, 1.6f, 1.7f},
                    new String[]{"Fecha", "Qué se pidió", "Motivo", "Pidió", "Estado", "Resolvió", "Trabajador"}, sub);
            if (r.correcciones().isEmpty()) {
                PdfPCell vacio = new PdfPCell(new Phrase("Sin correcciones.", normal));
                vacio.setColspan(7);
                c.addCell(vacio);
            }
            for (String[] f : r.correcciones()) {
                for (String v : f) {
                    c.addCell(new Phrase(Objects.toString(v, "—"), normal));
                }
            }
            doc.add(c);

            doc.add(new Paragraph("Incidencias", sub));
            PdfPTable in = tabla(new float[]{1.1f, 2.2f, 2f, 0.8f, 0.8f, 1f},
                    new String[]{"Folio", "Tipo", "Periodo", "Días", "Con goce", "Estado"}, sub);
            if (r.incidencias().isEmpty()) {
                PdfPCell vacio = new PdfPCell(new Phrase("Sin incidencias.", normal));
                vacio.setColspan(6);
                in.addCell(vacio);
            }
            for (String[] f : r.incidencias()) {
                for (String v : f) {
                    in.addCell(new Phrase(Objects.toString(v, "—"), normal));
                }
            }
            doc.add(in);
            doc.add(Chunk.NEWLINE);
        }

        doc.add(new Paragraph("Cada checada lleva un folio consecutivo y una huella SHA-256 encadenada a la anterior: "
                + "cualquier cambio posterior se detecta al verificar la cadena. Las correcciones nunca modifican una "
                + "checada; se registran aparte, con su motivo y quién las aprobó, y quedan en la bitácora del sistema. "
                + "La hora de cada checada es la del servidor, salvo las capturadas sin conexión, que usan la de la tablet.", chica));
        doc.add(Chunk.NEWLINE);
        doc.add(Chunk.NEWLINE);

        PdfPTable firmas = new PdfPTable(2);
        firmas.setWidthPercentage(90);
        firmas.addCell(firma("Firma del trabajador", normal));
        firmas.addCell(firma("Nombre y firma por el patrón", normal));
        doc.add(firmas);

        doc.close();
        return out.toByteArray();
    }

    private byte[] registroExcel(Registro r) {
        try (Excel x = new Excel()) {
            Excel.Hoja datos = x.hoja("Datos", "Registro electrónico de la jornada (art. 132 fr. XXXIV LFT)",
                    new String[]{"Concepto", "Valor"}, new int[]{24, 90});
            datos.fila("Patrón", r.empresa().getRazonSocial() + (r.empresa().getRfc() == null ? "" : " · RFC " + r.empresa().getRfc()));
            datos.fila("Trabajador", r.empleado().getNumeroEmpleado() + " · " + r.empleado().getNombreCompleto());
            datos.fila("Centro de trabajo", r.sucursal());
            datos.fila("Fecha de ingreso", r.empleado().getFechaIngreso());
            datos.fila("Periodo", DIA.format(r.desde()) + " al " + DIA.format(r.hasta()));
            datos.fila("Acuerdo de registro", r.acuerdo());
            datos.fila("Integridad del registro", r.cadena());
            datos.fila("Generado", r.generado());

            Excel.Hoja ch = x.hoja("Checadas", null,
                    new String[]{"Folio", "Fecha", "Hora", "Tipo", "Método", "Sin conexión", "Estado", "Huella SHA-256"},
                    new int[]{12, 11, 10, 9, 10, 9, 26, 66});
            for (String[] f : r.checadas()) {
                ch.fila((Object[]) f);
            }

            Excel.Hoja j = x.hoja("Jornada", null,
                    new String[]{"Fecha", "Estado", "Entrada", "Salida", "Horas trabajadas", "Horas extra", "Retardo (min)"},
                    new int[]{11, 22, 9, 9, 11, 10, 10});
            for (JornadaDiaDto d : r.dias()) {
                j.fila(d.fecha(), estado(d), d.entrada(), d.salida(), horas(d.minutosTrabajados()),
                        horas(d.minutosExtra()), d.minutosRetardo());
            }
            return x.bytes();
        }
    }

    // ------------------------------------------------------------------

    private static void dato(PdfPTable t, String etiqueta, String valor, Font fe, Font fv) {
        PdfPCell a = new PdfPCell(new Phrase(etiqueta, fe));
        PdfPCell b = new PdfPCell(new Phrase(valor, fv));
        for (PdfPCell c : List.of(a, b)) {
            c.setBorder(Rectangle.NO_BORDER);
            c.setPaddingBottom(3);
        }
        t.addCell(a);
        t.addCell(b);
    }

    private static PdfPTable tabla(float[] anchos, String[] columnas, Font f) {
        PdfPTable t = new PdfPTable(anchos);
        t.setWidthPercentage(100);
        t.setSpacingBefore(4);
        t.setSpacingAfter(10);
        t.setHeaderRows(1);
        for (String c : columnas) {
            PdfPCell cell = new PdfPCell(new Phrase(c, f));
            cell.setBackgroundColor(new Color(230, 233, 238));
            t.addCell(cell);
        }
        return t;
    }

    private static PdfPCell firma(String texto, Font f) {
        PdfPCell c = new PdfPCell(new Phrase("\n\n\n______________________________\n" + texto, f));
        c.setBorder(Rectangle.NO_BORDER);
        c.setHorizontalAlignment(Element.ALIGN_CENTER);
        return c;
    }

    private Empresa empresa() {
        return empresaRepository.findById(TenantContext.require()).orElseThrow();
    }

    private static String metodo(MetodoRegistro m) {
        return switch (m) {
            case FACIAL -> "Rostro";
            case PIN -> "PIN";
            case GAFETE -> "Gafete";
            case CORRECCION -> "Corrección";
        };
    }

    static String estado(JornadaDiaDto d) {
        return switch (d.estado()) {
            case "COMPLETA" -> "Completa";
            case "EN_CURSO" -> "En curso";
            case "SIN_SALIDA" -> "Sin salida";
            case "PENDIENTE" -> "Pendiente";
            case "FALTA" -> "Falta";
            case "DESCANSO" -> "Descanso";
            case "FESTIVO" -> "Festivo";
            case "DESCANSO_TRABAJADO" -> "Descanso trabajado";
            case "FESTIVO_TRABAJADO" -> "Festivo trabajado";
            case "SIN_TURNO" -> "Sin turno asignado";
            case "INCIDENCIA" -> d.incidencia() == null ? "Incidencia" : d.incidencia();
            default -> d.estado();
        };
    }

    /** Días trabajados en domingo (prima dominical, art. 71). */
    private static List<JornadaDiaDto> domingos(List<JornadaDiaDto> lista) {
        return lista.stream()
                .filter(d -> d.fecha().getDayOfWeek() == DayOfWeek.SUNDAY && d.minutosTrabajados() > 0)
                .toList();
    }

    /** El tipo de jornada que más se repite en el periodo ("Nocturna", "Diurna y mixta"…). */
    private static String tipoJornada(List<JornadaDiaDto> lista) {
        Map<String, Long> tipos = lista.stream().filter(d -> d.tipoJornada() != null)
                .collect(Collectors.groupingBy(JornadaDiaDto::tipoJornada, Collectors.counting()));
        if (tipos.isEmpty()) {
            return "—";
        }
        return tipos.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .map(e -> mx.com.checador.domain.horario.TipoJornada.valueOf(e.getKey()).etiqueta())
                .collect(Collectors.joining(" y "));
    }

    private static String estadoIncidencia(String estado) {
        return switch (estado) {
            case "APROBADA" -> "Aprobada";
            case "RECHAZADA" -> "Rechazada";
            case "CANCELADA" -> "Cancelada";
            default -> "Por aprobar";
        };
    }

    private static int cuenta(List<JornadaDiaDto> lista, String... estados) {
        Set<String> s = Set.of(estados);
        return (int) lista.stream().filter(d -> s.contains(d.estado())).count();
    }

    private static BigDecimal horas(int minutos) {
        return BigDecimal.valueOf(minutos).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
    }

    private static String hm(int minutos) {
        return (minutos / 60) + ":" + String.format("%02d", minutos % 60);
    }

    private static void validarRango(LocalDate desde, LocalDate hasta, int maxDias) {
        if (hasta.isBefore(desde)) {
            throw BusinessException.badRequest("La fecha final no puede ser anterior a la inicial.");
        }
        if (ChronoUnit.DAYS.between(desde, hasta) >= maxDias) {
            throw BusinessException.badRequest("El rango máximo de este reporte es de " + maxDias + " días.");
        }
    }

    /** "45 min", "1 h", "3 h 20 min". */
    private static String duracion(long minutos) {
        long m = Math.max(0, minutos);
        if (m < 60) {
            return m + " min";
        }
        long r = m % 60;
        return r == 0 ? (m / 60) + " h" : (m / 60) + " h " + r + " min";
    }
}
