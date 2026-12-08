package mx.com.checador.empleado.importacion;

import mx.com.checador.fiscal.FiscalService;
import lombok.RequiredArgsConstructor;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.catalogo.AreaService;
import mx.com.checador.catalogo.PuestoService;
import mx.com.checador.catalogo.dto.AreaRequest;
import mx.com.checador.catalogo.dto.PuestoRequest;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.empleado.Empleado;
import mx.com.checador.domain.empleado.EmpleadoRepository;
import mx.com.checador.domain.empleado.MetodoChecada;
import mx.com.checador.domain.horario.Turno;
import mx.com.checador.domain.horario.TurnoRepository;
import mx.com.checador.domain.organizacion.*;
import mx.com.checador.empleado.EmpleadoService;
import mx.com.checador.empleado.dto.EmpleadoAltaRequest;
import mx.com.checador.empleado.dto.EmpleadoDto;
import mx.com.checador.empleado.dto.EmpleadoRequest;
import mx.com.checador.empleado.importacion.LectorArchivo.FilaLeida;
import mx.com.checador.empleado.importacion.dto.ResultadoImportacionDto;
import mx.com.checador.empleado.importacion.dto.RevisionImportacionDto;
import mx.com.checador.empleado.importacion.dto.RevisionImportacionDto.FilaImportacionDto;
import mx.com.checador.horario.AsignacionTurnoService;
import mx.com.checador.horario.dto.AsignacionRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.*;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Alta masiva de empleados desde la plantilla de Excel.
 * revisar() no guarda nada; importar() vuelve a revisar el mismo archivo y guarda, en una sola transacción,
 * las filas sin error (todas o ninguna). Cada alta pasa por EmpleadoService, con su bitácora.
 */
@Service
@Transactional
@RequiredArgsConstructor
public class ImportacionEmpleadosService {

    private static final ZoneId MX = ZoneId.of("America/Mexico_City");
    private static final Pattern NUMERO = Pattern.compile("^[0-9]{1,8}$");
    private static final Pattern PIN = Pattern.compile("^[0-9]{4,6}$");
    private static final Pattern CORREO = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern TELEFONO = Pattern.compile("^[0-9 +()-]{7,20}$");
    private static final List<DateTimeFormatter> FECHAS = List.of(
            DateTimeFormatter.ofPattern("uuuu-M-d").withResolverStyle(ResolverStyle.STRICT),
            DateTimeFormatter.ofPattern("d/M/uuuu").withResolverStyle(ResolverStyle.STRICT),
            DateTimeFormatter.ofPattern("d-M-uuuu").withResolverStyle(ResolverStyle.STRICT),
            DateTimeFormatter.ofPattern("d.M.uuuu").withResolverStyle(ResolverStyle.STRICT));

    static final String LISTA = "LISTA";
    static final String AVISO = "AVISO";
    static final String ERROR = "ERROR";

    private final EmpleadoRepository empleadoRepository;
    private final SucursalRepository sucursalRepository;
    private final AreaRepository areaRepository;
    private final PuestoRepository puestoRepository;
    private final TurnoRepository turnoRepository;
    private final EmpleadoService empleadoService;
    private final AreaService areaService;
    private final PuestoService puestoService;
    private final AsignacionTurnoService asignacionTurnoService;
    private final FiscalService fiscal;
    private final BitacoraService bitacora;
    private final SecureRandom azar = new SecureRandom();

    // ------------------------------------------------------------------ plantilla

    @Transactional(readOnly = true)
    public byte[] plantilla() {
        Catalogos c = catalogos();
        return PlantillaEmpleados.crear(
                c.sucursales.values().stream().map(Sucursal::getNombre).sorted().toList(),
                c.areas.values().stream().filter(a -> Boolean.TRUE.equals(a.getActivo())).map(Area::getNombre).sorted().toList(),
                c.puestos.values().stream().filter(p -> Boolean.TRUE.equals(p.getActivo())).map(Puesto::getNombre).sorted().toList(),
                c.turnos.values().stream().map(Turno::getNombre).sorted().toList());
    }

    // ------------------------------------------------------------------ revisar

    @Transactional(readOnly = true)
    public RevisionImportacionDto revisar(MultipartFile archivo) {
        List<FilaRevisada> filas = revisarFilas(LectorArchivo.leer(archivo), catalogos());
        int listas = (int) filas.stream().filter(f -> LISTA.equals(f.estado())).count();
        int avisos = (int) filas.stream().filter(f -> AVISO.equals(f.estado())).count();
        int errores = filas.size() - listas - avisos;
        List<FilaImportacionDto> dtos = filas.stream()
                // primero lo que hay que corregir, luego los avisos, luego lo que está bien
                .sorted(Comparator.comparingInt((FilaRevisada f) -> ERROR.equals(f.estado()) ? 0 : AVISO.equals(f.estado()) ? 1 : 2)
                        .thenComparingInt(f -> f.leida.fila()))
                .map(FilaRevisada::dto)
                .toList();
        return new RevisionImportacionDto(filas.size(), listas, avisos, errores, dtos);
    }

    // ------------------------------------------------------------------ importar

    public ResultadoImportacionDto importar(MultipartFile archivo) {
        Catalogos c = catalogos();
        List<FilaRevisada> filas = revisarFilas(LectorArchivo.leer(archivo), c);
        List<FilaRevisada> validas = filas.stream().filter(f -> !ERROR.equals(f.estado())).toList();
        if (validas.isEmpty()) {
            throw BusinessException.unprocessable("Ninguna fila se puede guardar: todas tienen error.");
        }

        // 1. Áreas y puestos nuevos (una sola vez cada nombre).
        Map<String, Long> areaIds = new HashMap<>();
        Map<String, Long> puestoIds = new HashMap<>();
        List<String> areasCreadas = new ArrayList<>();
        List<String> puestosCreados = new ArrayList<>();
        for (FilaRevisada f : validas) {
            if (f.areaNueva != null && !areaIds.containsKey(Texto.normalizar(f.areaNueva))) {
                areaIds.put(Texto.normalizar(f.areaNueva), areaService.crear(new AreaRequest(f.areaNueva, null)).areaId());
                areasCreadas.add(f.areaNueva);
            }
            if (f.puestoNuevo != null && !puestoIds.containsKey(Texto.normalizar(f.puestoNuevo))) {
                puestoIds.put(Texto.normalizar(f.puestoNuevo), puestoService.crear(new PuestoRequest(f.puestoNuevo)).puestoId());
                puestosCreados.add(f.puestoNuevo);
            }
        }

        // 2. Empleados, cada uno con su PIN (el del archivo o uno asignado) y su turno.
        Map<String, Long> idPorNumero = new HashMap<>();
        List<PdfPines.Renglon> pinesAsignados = new ArrayList<>();
        List<Long> ids = new ArrayList<>();
        int conTurno = 0;
        int faltaRostro = 0;
        for (FilaRevisada f : validas) {
            Long areaId = f.areaId != null ? f.areaId : f.areaNueva == null ? null : areaIds.get(Texto.normalizar(f.areaNueva));
            Long puestoId = f.puestoId != null ? f.puestoId : f.puestoNuevo == null ? null : puestoIds.get(Texto.normalizar(f.puestoNuevo));
            EmpleadoRequest req = new EmpleadoRequest(f.numero, f.nombre, f.apellidoPaterno, f.apellidoMaterno,
                    f.correo, f.telefono, f.fechaIngreso, f.sucursal.getSucursalId(), areaId, puestoId, f.jefeId, f.metodo,
                    f.registroPatronalId, f.nss, f.curp, f.rfc);
            String pin = f.pin != null ? f.pin : pinNuevo();
            EmpleadoDto creado = empleadoService.crear(new EmpleadoAltaRequest(req, pin));
            idPorNumero.put(f.numero, creado.empleadoId());
            ids.add(creado.empleadoId());
            if (f.pin == null) {
                pinesAsignados.add(new PdfPines.Renglon(f.numero, creado.nombreCompleto(), f.sucursal.getNombre(), pin));
            }
            if (f.turno != null) {
                asignacionTurnoService.asignar(creado.empleadoId(), new AsignacionRequest(f.turno.getTurnoId(), null, f.fechaIngreso, null));
                conTurno++;
            }
            if (f.metodo == MetodoChecada.FACIAL) {
                faltaRostro++;
            }
        }

        // 3. Jefes que vienen en el mismo archivo: se ligan cuando ya existen.
        for (FilaRevisada f : validas) {
            if (f.jefeNumeroEnArchivo != null) {
                Empleado e = empleadoRepository.findById(idPorNumero.get(f.numero)).orElseThrow();
                e.setJefeId(idPorNumero.get(f.jefeNumeroEnArchivo));
                empleadoRepository.save(e);
            }
        }
        empleadoRepository.flush();

        bitacora.registrar("IMPORTACION", "empleado", null, null, Map.of(
                "archivo", Objects.toString(archivo.getOriginalFilename(), ""),
                "agregados", validas.size(),
                "omitidas", filas.size() - validas.size(),
                "areasCreadas", areasCreadas,
                "puestosCreados", puestosCreados));

        String pdf = null;
        String pdfNombre = null;
        if (!pinesAsignados.isEmpty()) {
            pdf = Base64.getEncoder().encodeToString(PdfPines.crear(pinesAsignados));
            pdfNombre = "pines-empleados-nuevos-" + LocalDate.now(MX) + ".pdf";
        }
        return new ResultadoImportacionDto(validas.size(), filas.size() - validas.size(), conTurno, pinesAsignados.size(),
                faltaRostro, areasCreadas, puestosCreados, ids, pdf, pdfNombre);
    }

    /** PIN de 4 dígitos, sin secuencias ni repeticiones obvias (1234, 1111, 4321). */
    private String pinNuevo() {
        while (true) {
            String p = String.format("%04d", azar.nextInt(10_000));
            boolean repetido = p.chars().distinct().count() == 1;
            boolean sube = true;
            boolean baja = true;
            for (int i = 1; i < 4; i++) {
                sube &= p.charAt(i) == p.charAt(i - 1) + 1;
                baja &= p.charAt(i) == p.charAt(i - 1) - 1;
            }
            if (!repetido && !sube && !baja) {
                return p;
            }
        }
    }

    // ------------------------------------------------------------------ revisión fila por fila

    private record Catalogos(Map<String, Sucursal> sucursales, Map<String, Area> areas, Map<String, Puesto> puestos,
                             Map<String, Turno> turnos, Map<String, Empleado> empleadosPorNumero) {
    }

    private Catalogos catalogos() {
        Function<List<Area>, Map<String, Area>> areasPorNombre = l -> l.stream()
                // si hay un área activa y otra inactiva con el mismo nombre, gana la activa
                .sorted(Comparator.comparing((Area a) -> !Boolean.TRUE.equals(a.getActivo())))
                .collect(Collectors.toMap(a -> Texto.normalizar(a.getNombre()), a -> a, (a, b) -> a, LinkedHashMap::new));
        return new Catalogos(
                sucursalRepository.findAll().stream().filter(s -> Boolean.TRUE.equals(s.getActivo()))
                        .collect(Collectors.toMap(s -> Texto.normalizar(s.getNombre()), s -> s, (a, b) -> a, LinkedHashMap::new)),
                areasPorNombre.apply(areaRepository.findAll()),
                puestoRepository.findAll().stream()
                        .sorted(Comparator.comparing((Puesto p) -> !Boolean.TRUE.equals(p.getActivo())))
                        .collect(Collectors.toMap(p -> Texto.normalizar(p.getNombre()), p -> p, (a, b) -> a, LinkedHashMap::new)),
                turnoRepository.findAll().stream().filter(t -> Boolean.TRUE.equals(t.getActivo()))
                        .collect(Collectors.toMap(t -> Texto.normalizar(t.getNombre()), t -> t, (a, b) -> a, LinkedHashMap::new)),
                empleadoRepository.findAll().stream()
                        .collect(Collectors.toMap(Empleado::getNumeroEmpleado, e -> e, (a, b) -> a)));
    }

    private List<FilaRevisada> revisarFilas(List<FilaLeida> leidas, Catalogos c) {
        LocalDate hoy = LocalDate.now(MX);
        Map<String, Integer> primeraFilaPorNumero = new HashMap<>();
        List<FilaRevisada> filas = new ArrayList<>();
        for (FilaLeida l : leidas) {
            FilaRevisada f = new FilaRevisada(l);
            revisar(f, c, hoy, primeraFilaPorNumero);
            filas.add(f);
        }

        // Jefes: en la base de datos o en otra fila del archivo (que no tenga error).
        Map<String, FilaRevisada> porNumero = new HashMap<>();
        for (FilaRevisada f : filas) {
            if (f.numero != null) {
                porNumero.putIfAbsent(f.numero, f);
            }
        }
        for (FilaRevisada f : filas) {
            String jefe = soloDigitos(f.leida.get(Campo.JEFE));
            if (jefe.isEmpty()) {
                continue;
            }
            if (jefe.equals(f.numero)) {
                f.error("Un empleado no puede ser su propio jefe.");
                continue;
            }
            Empleado enBase = c.empleadosPorNumero.get(jefe);
            FilaRevisada enArchivo = porNumero.get(jefe);
            if (enBase != null) {
                if (!Boolean.TRUE.equals(enBase.getActivo())) {
                    f.error("El jefe " + jefe + " (" + enBase.getNombreCompleto() + ") está dado de baja.");
                } else {
                    f.jefeId = enBase.getEmpleadoId();
                }
            } else if (enArchivo != null) {
                if (enArchivo.tieneError()) {
                    f.error("Su jefe (" + jefe + ", fila " + enArchivo.leida.fila() + ") tiene error: corrígelo primero.");
                } else {
                    f.jefeNumeroEnArchivo = jefe;
                }
            } else {
                f.error("No existe el jefe con número " + jefe + ".");
            }
        }
        return filas;
    }

    private void revisar(FilaRevisada f, Catalogos c, LocalDate hoy, Map<String, Integer> primeraFilaPorNumero) {
        FilaLeida l = f.leida;

        // Número de empleado
        String numero = soloDigitos(l.get(Campo.NUMERO));
        if (l.get(Campo.NUMERO).isEmpty()) {
            f.error("Falta el número de empleado.");
        } else if (!NUMERO.matcher(numero).matches() || !numero.equals(l.get(Campo.NUMERO).replace(" ", ""))) {
            f.error("El número \"" + l.get(Campo.NUMERO) + "\" debe tener solo dígitos (máximo 8).");
        } else {
            f.numero = numero;
            Empleado existente = c.empleadosPorNumero.get(numero);
            Integer repetido = primeraFilaPorNumero.putIfAbsent(numero, l.fila());
            if (existente != null) {
                f.error("El número " + numero + " ya es de " + existente.getNombreCompleto() + ".");
            } else if (repetido != null) {
                f.error("El número " + numero + " se repite: ya está en la fila " + repetido + ".");
            }
        }

        // Nombre
        f.nombre = texto(f, l.get(Campo.NOMBRE), "el nombre", true);
        f.apellidoPaterno = texto(f, l.get(Campo.APELLIDO_PATERNO), "el apellido paterno", true);
        f.apellidoMaterno = texto(f, l.get(Campo.APELLIDO_MATERNO), "el apellido materno", false);

        // Fecha de ingreso
        String fecha = l.get(Campo.FECHA_INGRESO);
        if (fecha.isEmpty()) {
            f.error("Falta la fecha de ingreso.");
        } else {
            f.fechaIngreso = fecha(fecha);
            if (f.fechaIngreso == null) {
                f.error("La fecha de ingreso \"" + fecha + "\" no es válida (usa día/mes/año).");
            } else if (f.fechaIngreso.isAfter(hoy)) {
                f.error("La fecha de ingreso no puede ser futura.");
            }
        }

        // Sucursal (obligatoria y existente: no se crean sucursales desde aquí)
        String sucursal = l.get(Campo.SUCURSAL);
        if (sucursal.isEmpty()) {
            f.error("Falta la sucursal.");
        } else {
            f.sucursal = c.sucursales.get(Texto.normalizar(sucursal));
            if (f.sucursal == null) {
                f.error("No existe la sucursal \"" + sucursal + "\"." + sugerencia(sucursal,
                        c.sucursales.values().stream().map(Sucursal::getNombre).toList()));
            }
        }

        // Área y puesto: si no existen, se crean
        String area = l.get(Campo.AREA);
        if (!area.isEmpty()) {
            Area a = c.areas.get(Texto.normalizar(area));
            if (a != null) {
                f.areaId = a.getAreaId();
                f.areaNombre = a.getNombre();
                if (!Boolean.TRUE.equals(a.getActivo())) {
                    f.aviso("El área \"" + a.getNombre() + "\" está inactiva.");
                }
            } else if (area.length() > 120) {
                f.error("El nombre del área es muy largo (máximo 120).");
            } else {
                f.areaNueva = area;
                f.areaNombre = area;
                f.aviso("Se creará el área \"" + area + "\".");
            }
        }
        String puesto = l.get(Campo.PUESTO);
        if (!puesto.isEmpty()) {
            Puesto p = c.puestos.get(Texto.normalizar(puesto));
            if (p != null) {
                f.puestoId = p.getPuestoId();
                f.puestoNombre = p.getNombre();
            } else if (puesto.length() > 120) {
                f.error("El nombre del puesto es muy largo (máximo 120).");
            } else {
                f.puestoNuevo = puesto;
                f.puestoNombre = puesto;
                f.aviso("Se creará el puesto \"" + puesto + "\".");
            }
        }

        // Turno
        String turno = l.get(Campo.TURNO);
        if (turno.isEmpty()) {
            f.aviso("Sin turno: no podrá checar hasta asignarle uno.");
        } else {
            f.turno = c.turnos.get(Texto.normalizar(turno));
            if (f.turno == null) {
                f.error("No existe el turno \"" + turno + "\"." + sugerencia(turno,
                        c.turnos.values().stream().map(Turno::getNombre).toList()));
            }
        }

        // Contacto
        String correo = l.get(Campo.CORREO);
        if (!correo.isEmpty()) {
            if (correo.length() > 160 || !CORREO.matcher(correo).matches()) {
                f.error("El correo \"" + correo + "\" no es válido.");
            } else {
                f.correo = correo;
            }
        }
        String telefono = l.get(Campo.TELEFONO);
        if (!telefono.isEmpty()) {
            if (!TELEFONO.matcher(telefono).matches()) {
                f.error("El teléfono \"" + telefono + "\" no es válido.");
            } else {
                f.telefono = telefono;
            }
        }

        // Cómo checa
        String metodo = Texto.normalizar(l.get(Campo.METODO));
        if (metodo.isEmpty() || metodo.equals("rostro") || metodo.equals("facial") || metodo.equals("cara")) {
            f.metodo = MetodoChecada.FACIAL;
        } else if (metodo.equals("pin")) {
            f.metodo = MetodoChecada.PIN;
        } else {
            f.error("\"" + l.get(Campo.METODO) + "\" no es válido en Cómo checa: escribe Rostro o PIN.");
        }

        // PIN
        String pin = l.get(Campo.PIN);
        if (pin.isEmpty()) {
            f.nota("PIN asignado por el sistema.");
        } else if (!PIN.matcher(pin).matches()) {
            f.error("El PIN debe tener de 4 a 6 dígitos.");
        } else {
            f.pin = pin;
        }

        // NSS, CURP, RFC y registro patronal (opcionales)
        try {
            f.nss = FiscalService.nss(l.get(Campo.NSS));
        } catch (BusinessException ex) {
            f.error(ex.getMessage());
        }
        try {
            f.curp = FiscalService.curp(l.get(Campo.CURP));
        } catch (BusinessException ex) {
            f.error(ex.getMessage());
        }
        try {
            f.rfc = FiscalService.rfcPersona(l.get(Campo.RFC));
        } catch (BusinessException ex) {
            f.error(ex.getMessage());
        }
        String registro = l.get(Campo.REGISTRO_PATRONAL);
        if (!registro.isEmpty()) {
            Optional<Long> rp = fiscal.registroPorClave(registro);
            if (rp.isEmpty()) {
                f.error("El registro patronal \"" + registro + "\" no está dado de alta en Configuración.");
            } else {
                f.registroPatronalId = rp.get();
            }
        }
    }

    private static String texto(FilaRevisada f, String valor, String que, boolean obligatorio) {
        if (valor.isEmpty()) {
            if (obligatorio) {
                f.error("Falta " + que + ".");
            }
            return null;
        }
        if (valor.length() > 80) {
            f.error("El texto de " + que + " es muy largo (máximo 80).");
            return null;
        }
        return valor;
    }

    private static LocalDate fecha(String s) {
        String t = s.trim();
        if (t.length() > 10 && t.charAt(10) == ' ') {
            t = t.substring(0, 10); // "2025-03-01 00:00:00"
        }
        for (DateTimeFormatter f : FECHAS) {
            try {
                return LocalDate.parse(t, f);
            } catch (DateTimeParseException ignored) {
                // se intenta el siguiente formato
            }
        }
        return null;
    }

    private static String sugerencia(String buscado, List<String> opciones) {
        String p = Texto.parecido(buscado, opciones);
        return p == null ? "" : " ¿Quisiste decir " + p + "?";
    }

    private static String soloDigitos(String s) {
        return s == null ? "" : s.replace(" ", "").trim();
    }

    /** Una fila con lo que se entendió de ella y lo que hay que decirle al usuario. */
    private static final class FilaRevisada {
        final FilaLeida leida;
        final List<String> errores = new ArrayList<>();
        final List<String> avisos = new ArrayList<>();
        final List<String> notas = new ArrayList<>();

        String numero;
        String nombre;
        String apellidoPaterno;
        String apellidoMaterno;
        LocalDate fechaIngreso;
        Sucursal sucursal;
        Long areaId;
        String areaNueva;
        String areaNombre;
        Long puestoId;
        String puestoNuevo;
        String puestoNombre;
        Turno turno;
        Long jefeId;
        String jefeNumeroEnArchivo;
        String correo;
        String telefono;
        MetodoChecada metodo;
        String pin;
        String nss;
        String curp;
        String rfc;
        Long registroPatronalId;

        FilaRevisada(FilaLeida leida) {
            this.leida = leida;
        }

        void error(String m) {
            errores.add(m);
        }

        void aviso(String m) {
            avisos.add(m);
        }

        void nota(String m) {
            notas.add(m);
        }

        boolean tieneError() {
            return !errores.isEmpty();
        }

        String estado() {
            return tieneError() ? ERROR : avisos.isEmpty() ? LISTA : AVISO;
        }

        FilaImportacionDto dto() {
            List<String> mensajes = tieneError() ? errores : avisos.isEmpty() ? notas : avisos;
            String nombreCompleto = String.join(" ", Arrays.stream(new String[]{
                            leida.get(Campo.NOMBRE), leida.get(Campo.APELLIDO_PATERNO), leida.get(Campo.APELLIDO_MATERNO)})
                    .filter(s -> !s.isEmpty()).toList());
            Map<String, String> original = new LinkedHashMap<>();
            for (Campo c : Campo.values()) {
                original.put(c.titulo, leida.get(c));
            }
            return new FilaImportacionDto(leida.fila(), estado(), leida.get(Campo.NUMERO), nombreCompleto,
                    sucursal != null ? sucursal.getNombre() : leida.get(Campo.SUCURSAL),
                    areaNombre != null ? areaNombre : leida.get(Campo.AREA),
                    puestoNombre != null ? puestoNombre : leida.get(Campo.PUESTO),
                    turno != null ? turno.getNombre() : leida.get(Campo.TURNO),
                    List.copyOf(mensajes), original);
        }
    }
}
