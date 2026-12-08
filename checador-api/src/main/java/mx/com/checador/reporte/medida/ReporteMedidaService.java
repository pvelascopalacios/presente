package mx.com.checador.reporte.medida;

import mx.com.checador.fiscal.FiscalDtos;
import mx.com.checador.fiscal.FiscalService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import mx.com.checador.security.AlcanceService;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.empleado.Empleado;
import mx.com.checador.domain.empleado.EmpleadoRepository;
import mx.com.checador.domain.organizacion.*;
import mx.com.checador.jornada.JornadaService;
import mx.com.checador.jornada.dto.JornadaDiaDto;
import mx.com.checador.reporte.medida.ColumnaReporte.Nivel;
import mx.com.checador.reporte.medida.ReporteMedidaDtos.*;
import mx.com.checador.tenant.TenantContext;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * "Reporte a tu medida": el usuario elige columnas, orden, encabezados y formato, y descarga un CSV
 * (para cargarlo directo en su sistema de nómina). Los números salen de jornada_dia, igual que los demás reportes.
 */
@Service
@Transactional
@RequiredArgsConstructor
public class ReporteMedidaService {

    private static final int MAX_DIAS = 93;
    private static final int FILAS_VISTA_PREVIA = 5;
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Locale ES = Locale.forLanguageTag("es-MX");
    private static final Map<String, String> ESTADOS = Map.ofEntries(
            Map.entry("COMPLETA", "Completa"), Map.entry("EN_CURSO", "En curso"), Map.entry("SIN_SALIDA", "Sin salida"),
            Map.entry("PENDIENTE", "Pendiente"), Map.entry("FALTA", "Falta"), Map.entry("DESCANSO", "Descanso"),
            Map.entry("FESTIVO", "Festivo"), Map.entry("DESCANSO_TRABAJADO", "Descanso trabajado"),
            Map.entry("FESTIVO_TRABAJADO", "Festivo trabajado"), Map.entry("SIN_TURNO", "Sin turno"),
            Map.entry("INCIDENCIA", "Incidencia"));
    private static final Set<String> TRABAJADOS = Set.of("COMPLETA", "EN_CURSO", "SIN_SALIDA", "DESCANSO_TRABAJADO",
            "FESTIVO_TRABAJADO", "SIN_TURNO");

    private final FiscalService fiscal;
    private final AlcanceService alcance;
    private final JornadaService jornadas;
    private final EmpleadoRepository empleadoRepository;
    private final SucursalRepository sucursalRepository;
    private final AreaRepository areaRepository;
    private final PuestoRepository puestoRepository;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final BitacoraService bitacora;

    /** Archivo listo para descargar. */
    public record Csv(String nombre, byte[] contenido) {
    }

    // ------------------------------------------------------------------ catálogo

    @Transactional(readOnly = true)
    public List<ColumnaDto> columnas() {
        return Arrays.stream(ColumnaReporte.values())
                .map(c -> new ColumnaDto(c.name(), c.titulo, c.grupo, c.nivel.name(), c.encabezado))
                .toList();
    }

    // ------------------------------------------------------------------ generar

    @Transactional(readOnly = true)
    public VistaPreviaDto vistaPrevia(GenerarRequest req) {
        Tabla t = tabla(req);
        return new VistaPreviaDto(t.encabezados, t.filas.stream().limit(FILAS_VISTA_PREVIA).toList(), t.filas.size());
    }

    @Transactional(readOnly = true)
    public Csv csv(GenerarRequest req) {
        Tabla t = tabla(req);
        char sep = "PUNTO_Y_COMA".equals(req.config().separador()) ? ';' : ',';
        StringBuilder sb = new StringBuilder("﻿"); // BOM: Excel abre bien los acentos
        sb.append(linea(t.encabezados, sep));
        for (List<String> f : t.filas) {
            sb.append(linea(f, sep));
        }
        String nombre = "reporte_" + req.desde() + "_" + req.hasta() + ".csv";
        return new Csv(nombre, sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    private record Tabla(List<String> encabezados, List<List<String>> filas) {
    }

    private record Datos(String sucursal, String area, String puesto, FiscalDtos.DatosFiscales fiscal) {
    }

    private Tabla tabla(GenerarRequest req) {
        LocalDate desde = req.desde();
        LocalDate hasta = req.hasta();
        if (hasta.isBefore(desde)) {
            throw BusinessException.badRequest("La fecha final no puede ser anterior a la inicial.");
        }
        if (ChronoUnit.DAYS.between(desde, hasta) >= MAX_DIAS) {
            throw BusinessException.badRequest("El periodo máximo es de " + MAX_DIAS + " días.");
        }
        Config cfg = req.config();
        validar(cfg);
        boolean hhmm = "HHMM".equals(cfg.formatoHoras());

        Map<Long, String> sucursales = sucursalRepository.findAll().stream()
                .collect(Collectors.toMap(Sucursal::getSucursalId, Sucursal::getNombre));
        Map<Long, String> areas = areaRepository.findAll().stream().collect(Collectors.toMap(Area::getAreaId, Area::getNombre));
        Map<Long, String> puestos = puestoRepository.findAll().stream()
                .collect(Collectors.toMap(Puesto::getPuestoId, Puesto::getNombre));

        List<JornadaDiaDto> dias = jornadas.listar(desde, hasta, null);
        Map<Long, FiscalDtos.DatosFiscales> fiscales = fiscal.todos();
        java.util.Optional<java.util.Set<Long>> enFiscal = fiscal.filtro(req.razonSocialId(), req.registroPatronalId());
        Map<Long, List<JornadaDiaDto>> porEmpleado = dias.stream()
                .collect(Collectors.groupingBy(JornadaDiaDto::empleadoId, LinkedHashMap::new, Collectors.toList()));

        // Empleados: los activos más los que tienen días en el periodo (por ejemplo, una baja a medio mes).
        Predicate<Empleado> enSucursal = e -> req.sucursalId() == null || req.sucursalId().equals(e.getSucursalId());
        List<Empleado> empleados = empleadoRepository.findAll().stream()
                .filter(e -> Boolean.TRUE.equals(e.getActivo()) || porEmpleado.containsKey(e.getEmpleadoId()))
                .filter(enSucursal)
                .filter(e -> alcance.ve(e.getEmpleadoId()))
                .filter(e -> enFiscal.isEmpty() || enFiscal.get().contains(e.getEmpleadoId()))
                .sorted(Comparator.comparing(Empleado::getApellidoPaterno, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(e -> Objects.toString(e.getApellidoMaterno(), ""), String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(Empleado::getNombre, String.CASE_INSENSITIVE_ORDER))
                .toList();

        List<String> encabezados = cfg.columnas().stream()
                .map(c -> c.encabezado() == null || c.encabezado().isBlank() ? c.id().encabezado : limpiar(c.encabezado()))
                .toList();
        List<List<String>> filas = new ArrayList<>();
        for (Empleado e : empleados) {
            Datos d = new Datos(sucursales.get(e.getSucursalId()),
                    e.getAreaId() == null ? null : areas.get(e.getAreaId()),
                    e.getPuestoId() == null ? null : puestos.get(e.getPuestoId()),
                    fiscales.getOrDefault(e.getEmpleadoId(), FiscalDtos.DatosFiscales.VACIO));
            List<JornadaDiaDto> lista = porEmpleado.getOrDefault(e.getEmpleadoId(), List.of());
            if (cfg.nivel() == Nivel.DIA) {
                for (JornadaDiaDto j : lista) {
                    filas.add(cfg.columnas().stream().map(c -> valorDia(c.id(), e, d, j, hhmm)).toList());
                }
            } else {
                filas.add(cfg.columnas().stream().map(c -> valorEmpleado(c.id(), e, d, lista, hhmm)).toList());
            }
        }
        if (cfg.nivel() == Nivel.DIA) {
            filas = ordenarPorFecha(filas, empleados, porEmpleado);
        }
        return new Tabla(encabezados, filas);
    }

    /**
     * Las filas por día se arman empleado por empleado; aquí se reordenan por fecha y luego por empleado,
     * que es como las espera la mayoría de los sistemas de nómina.
     */
    private List<List<String>> ordenarPorFecha(List<List<String>> filas, List<Empleado> empleados,
                                               Map<Long, List<JornadaDiaDto>> porEmpleado) {
        record Llave(LocalDate fecha, int empleado, List<String> fila) {
        }
        List<Llave> llaves = new ArrayList<>();
        int i = 0;
        for (int pos = 0; pos < empleados.size(); pos++) {
            for (JornadaDiaDto j : porEmpleado.getOrDefault(empleados.get(pos).getEmpleadoId(), List.of())) {
                llaves.add(new Llave(j.fecha(), pos, filas.get(i++)));
            }
        }
        return llaves.stream()
                .sorted(Comparator.comparing(Llave::fecha).thenComparingInt(Llave::empleado))
                .map(Llave::fila)
                .toList();
    }

    private static void validar(Config cfg) {
        Set<ColumnaReporte> vistas = EnumSet.noneOf(ColumnaReporte.class);
        for (ColumnaElegida c : cfg.columnas()) {
            if (!c.id().sirvePara(cfg.nivel())) {
                throw BusinessException.badRequest("La columna \"" + c.id().titulo + "\" no aplica a un reporte "
                        + (cfg.nivel() == Nivel.DIA ? "por día." : "por empleado."));
            }
            if (!vistas.add(c.id())) {
                throw BusinessException.badRequest("La columna \"" + c.id().titulo + "\" está repetida.");
            }
        }
    }

    // ------------------------------------------------------------------ valores

    private String valorDia(ColumnaReporte c, Empleado e, Datos d, JornadaDiaDto j, boolean hhmm) {
        return switch (c) {
            case FECHA -> FECHA.format(j.fecha());
            case DIA_SEMANA -> capital(j.fecha().getDayOfWeek().getDisplayName(TextStyle.FULL, ES));
            case ESTADO -> ESTADOS.getOrDefault(j.estado(), j.estado());
            case INCIDENCIA -> nz(j.incidencia());
            case TURNO -> nz(j.turno());
            case TIPO_JORNADA -> j.tipoJornada() == null ? "" : capital(j.tipoJornada().toLowerCase(ES));
            case ENTRADA -> nz(j.entrada());
            case SALIDA -> nz(j.salida());
            case CHECADAS -> String.valueOf(j.checadas());
            case HORAS_TRABAJADAS -> horas(j.minutosTrabajados(), hhmm);
            case HORAS_ORDINARIAS -> horas(j.minutosOrdinarios(), hhmm);
            case HORAS_EXTRA -> horas(j.minutosExtra(), hhmm);
            case MIN_RETARDO -> String.valueOf(j.minutosRetardo());
            case MIN_SALIDA_ANTICIPADA -> String.valueOf(j.minutosSalidaAnticipada());
            case HORAS_DESCANSO_TRABAJADO -> horas(j.minutosDescansoTrabajado(), hhmm);
            default -> valorEmpleadoBase(c, e, d);
        };
    }

    private String valorEmpleado(ColumnaReporte c, Empleado e, Datos d, List<JornadaDiaDto> l, boolean hhmm) {
        return switch (c) {
            case DIAS_TRABAJADOS -> String.valueOf(l.stream().filter(j -> TRABAJADOS.contains(j.estado())).count());
            case FALTAS -> cuenta(l, j -> "FALTA".equals(j.estado()));
            case RETARDOS -> cuenta(l, j -> j.minutosRetardo() > 0);
            case TOTAL_MIN_RETARDO -> String.valueOf(l.stream().mapToInt(JornadaDiaDto::minutosRetardo).sum());
            case SALIDAS_ANTICIPADAS -> cuenta(l, j -> j.minutosSalidaAnticipada() > 0);
            case DIAS_SIN_SALIDA -> cuenta(l, j -> "SIN_SALIDA".equals(j.estado()));
            case TOTAL_HORAS_TRABAJADAS -> horas(l.stream().mapToInt(JornadaDiaDto::minutosTrabajados).sum(), hhmm);
            case TOTAL_HORAS_ORDINARIAS -> horas(l.stream().mapToInt(JornadaDiaDto::minutosOrdinarios).sum(), hhmm);
            case TOTAL_HORAS_EXTRA -> horas(l.stream().mapToInt(JornadaDiaDto::minutosExtra).sum(), hhmm);
            case DOMINGOS_TRABAJADOS -> cuenta(l, j -> j.fecha().getDayOfWeek() == DayOfWeek.SUNDAY
                    && TRABAJADOS.contains(j.estado()) && j.minutosTrabajados() > 0);
            case DESCANSOS_TRABAJADOS -> cuenta(l, j -> "DESCANSO_TRABAJADO".equals(j.estado()));
            case FESTIVOS_TRABAJADOS -> cuenta(l, j -> "FESTIVO_TRABAJADO".equals(j.estado()));
            case VACACIONES -> cuenta(l, j -> incidenciaContiene(j, "vacacion"));
            case INCAPACIDADES -> cuenta(l, j -> incidenciaContiene(j, "incapacidad"));
            case PERMISOS -> cuenta(l, j -> incidenciaContiene(j, "permiso") || incidenciaContiene(j, "economico"));
            case DIAS_INCIDENCIA -> cuenta(l, j -> "INCIDENCIA".equals(j.estado()));
            default -> valorEmpleadoBase(c, e, d);
        };
    }

    private static String valorEmpleadoBase(ColumnaReporte c, Empleado e, Datos d) {
        return switch (c) {
            case NUMERO -> e.getNumeroEmpleado();
            case NOMBRE -> e.getNombreCompleto();
            case APELLIDO_PATERNO -> e.getApellidoPaterno();
            case APELLIDO_MATERNO -> nz(e.getApellidoMaterno());
            case NOMBRES -> e.getNombre();
            case SUCURSAL -> nz(d.sucursal());
            case AREA -> nz(d.area());
            case PUESTO -> nz(d.puesto());
            case FECHA_INGRESO -> e.getFechaIngreso() == null ? "" : FECHA.format(e.getFechaIngreso());
            case NSS -> nz(e.getNss());
            case CURP -> nz(e.getCurp());
            case RFC -> nz(e.getRfc());
            case RAZON_SOCIAL -> nz(d.fiscal().razonSocial());
            case RFC_PATRON -> nz(d.fiscal().rfcPatron());
            case REGISTRO_PATRONAL -> nz(d.fiscal().registroPatronal());
            default -> "";
        };
    }

    private static boolean incidenciaContiene(JornadaDiaDto j, String palabra) {
        if (!"INCIDENCIA".equals(j.estado()) || j.incidencia() == null) {
            return false;
        }
        String n = Normalizer.normalize(j.incidencia(), Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        return n.contains(palabra);
    }

    private static String cuenta(List<JornadaDiaDto> l, Predicate<JornadaDiaDto> p) {
        return String.valueOf(l.stream().filter(p).count());
    }

    private static String horas(int minutos, boolean hhmm) {
        if (hhmm) {
            return (minutos / 60) + ":" + String.format("%02d", minutos % 60);
        }
        return java.math.BigDecimal.valueOf(minutos).divide(java.math.BigDecimal.valueOf(60), 2, java.math.RoundingMode.HALF_UP)
                .toPlainString();
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String limpiar(String encabezado) {
        return encabezado.replaceAll("[\\r\\n\\t]", " ").trim();
    }

    // ------------------------------------------------------------------ CSV

    private static String linea(List<String> valores, char sep) {
        return valores.stream().map(v -> celda(v, sep)).collect(Collectors.joining(String.valueOf(sep))) + "\r\n";
    }

    private static String celda(String v, char sep) {
        String s = v == null ? "" : v;
        // Un texto que empieza con = + - @ lo ejecutaría Excel como fórmula: se le antepone un apóstrofo.
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0 && !s.matches("-?\\d+(\\.\\d+)?")) {
            s = "'" + s;
        }
        if (s.indexOf(sep) >= 0 || s.indexOf('"') >= 0 || s.indexOf('\n') >= 0 || s.indexOf('\r') >= 0) {
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    // ------------------------------------------------------------------ plantillas

    @Transactional(readOnly = true)
    public List<PlantillaDto> plantillas() {
        return jdbc.query("SELECT reporte_plantilla_id, nombre, config::text AS config FROM reporte_plantilla ORDER BY lower(nombre)",
                (rs, i) -> new PlantillaDto(rs.getLong("reporte_plantilla_id"), rs.getString("nombre"), leer(rs.getString("config"))));
    }

    public PlantillaDto crearPlantilla(PlantillaRequest req) {
        validar(req.config());
        try {
            Long id = jdbc.queryForObject("""
                    INSERT INTO reporte_plantilla (empresa_id, nombre, config) VALUES (?, ?, ?::jsonb)
                    RETURNING reporte_plantilla_id
                    """, Long.class, TenantContext.require(), req.nombre().trim(), escribir(req.config()));
            PlantillaDto dto = new PlantillaDto(id, req.nombre().trim(), req.config());
            bitacora.registrar("ALTA", "reporte_plantilla", id, null, Map.of("nombre", dto.nombre()));
            return dto;
        } catch (DuplicateKeyException ex) {
            throw BusinessException.conflict("Ya hay una plantilla con ese nombre.");
        }
    }

    public PlantillaDto actualizarPlantilla(Long id, PlantillaRequest req) {
        validar(req.config());
        try {
            int n = jdbc.update("UPDATE reporte_plantilla SET nombre = ?, config = ?::jsonb WHERE reporte_plantilla_id = ?",
                    req.nombre().trim(), escribir(req.config()), id);
            if (n == 0) {
                throw BusinessException.notFound("La plantilla no existe.");
            }
        } catch (DuplicateKeyException ex) {
            throw BusinessException.conflict("Ya hay una plantilla con ese nombre.");
        }
        bitacora.registrar("CAMBIO", "reporte_plantilla", id, null, Map.of("nombre", req.nombre().trim()));
        return new PlantillaDto(id, req.nombre().trim(), req.config());
    }

    public void borrarPlantilla(Long id) {
        if (jdbc.update("DELETE FROM reporte_plantilla WHERE reporte_plantilla_id = ?", id) == 0) {
            throw BusinessException.notFound("La plantilla no existe.");
        }
        bitacora.registrar("BAJA", "reporte_plantilla", id, null, null);
    }

    private String escribir(Config c) {
        try {
            return json.writeValueAsString(c);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private Config leer(String s) {
        try {
            return json.readValue(s, Config.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Plantilla dañada.", e);
        }
    }
}
