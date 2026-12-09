package mx.com.checador.kiosco;

import lombok.RequiredArgsConstructor;
import mx.com.checador.biometria.AppKioscoProperties;
import mx.com.checador.biometria.BiometriaCrypto;
import mx.com.checador.biometria.BiometriaProperties;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.common.Hashes;
import mx.com.checador.domain.acuerdo.EmpleadoAcuerdo;
import mx.com.checador.domain.acuerdo.EmpleadoAcuerdoRepository;
import mx.com.checador.domain.empleado.Empleado;
import mx.com.checador.domain.empleado.EmpleadoRepository;
import mx.com.checador.domain.empleado.MetodoChecada;
import mx.com.checador.domain.organizacion.SucursalRepository;
import mx.com.checador.domain.rostro.EmpleadoRostro;
import mx.com.checador.domain.rostro.EmpleadoRostroRepository;
import mx.com.checador.domain.rostro.EnrolamientoCodigo;
import mx.com.checador.domain.rostro.EnrolamientoCodigoRepository;
import mx.com.checador.kiosco.dto.*;
import mx.com.checador.security.DispositivoPrincipal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/** Lado de la tablet: enrolamiento de rostro, descarga de plantillas, configuración y versión de la app. */
@Service
@RequiredArgsConstructor
public class KioscoRostroService {

    private final EnrolamientoCodigoRepository codigoRepository;
    private final EmpleadoRepository empleadoRepository;
    private final EmpleadoAcuerdoRepository firmaRepository;
    private final EmpleadoRostroRepository rostroRepository;
    private final SucursalRepository sucursalRepository;
    private final ZonaHorariaService zonas;
    private final BiometriaProperties props;
    private final AppKioscoProperties app;
    private final BiometriaCrypto crypto;
    private final BitacoraService bitacora;
    private final PruebaVidaConfig pruebaVida;
    private final ZonaChecado zonaChecado;
    private final mx.com.checador.gafete.GafeteService gafetes;
    private final mx.com.checador.dispositivo.SalidaKioscoService salidaKiosco;

    @Value("${checador.kiosco.rebote-segundos:120}")
    private long reboteSegundos;

    @Transactional(readOnly = true)
    public EnrolamientoInfoDto verificarCodigo(String codigo) {
        EnrolamientoCodigo c = codigo(codigo);
        Empleado e = empleadoActivo(c.getEmpleadoId());
        Instant consentimiento = firmaRepository.deEmpleado(e.getEmpleadoId()).stream()
                .filter(f -> Boolean.TRUE.equals(f.getConsentimientoBiometrico()))
                .map(EmpleadoAcuerdo::getFirmadoEn)
                .max(Comparator.naturalOrder())
                .orElseThrow(() -> BusinessException.unprocessable("Sin consentimiento biométrico no se puede dar de alta el rostro."));
        return new EnrolamientoInfoDto(e.getEmpleadoId(), e.getNumeroEmpleado(), e.getNombreCompleto(), c.getExpiraEn(),
                consentimiento, props.minPlantillas(), props.maxPlantillas());
    }

    /** Usa el código, reemplaza las plantillas anteriores del empleado y lo pasa a checar con rostro. */
    @Transactional
    public void completarEnrolamiento(DispositivoPrincipal d, EnrolamientoRequest req) {
        EnrolamientoCodigo c = codigo(req.codigo());
        Empleado e = empleadoActivo(c.getEmpleadoId());
        if (d.personal() && !d.empleadoId().equals(e.getEmpleadoId())) {
            throw BusinessException.unprocessable("Este código es de otro empleado; úsalo en su celular o en una tablet.");
        }
        if (!props.modelo().equals(req.modelo())) {
            throw BusinessException.unprocessable("La tablet usa otro modelo de rostro. Actualiza la app.");
        }
        int n = req.plantillas().size();
        if (n < props.minPlantillas() || n > props.maxPlantillas()) {
            throw BusinessException.badRequest("Se necesitan de " + props.minPlantillas() + " a " + props.maxPlantillas() + " fotos.");
        }
        if (!firmaRepository.conConsentimientoBiometrico(e.getEmpleadoId())) {
            throw BusinessException.unprocessable("Sin consentimiento biométrico no se puede dar de alta el rostro.");
        }

        List<byte[]> vectores = new ArrayList<>();
        for (EnrolamientoRequest.Plantilla p : req.plantillas()) {
            vectores.add(validarEmbedding(p.embedding()));
        }

        c.setUsadoEn(Instant.now());
        c.setDispositivoId(d.dispositivoId());
        codigoRepository.saveAndFlush(c);

        int anteriores = rostroRepository.borrarDeEmpleado(e.getEmpleadoId());
        String asociado = BiometriaCrypto.asociado(e.getEmpresaId(), e.getEmpleadoId(), props.modelo());
        for (int i = 0; i < n; i++) {
            EnrolamientoRequest.Plantilla p = req.plantillas().get(i);
            EmpleadoRostro r = new EmpleadoRostro();
            r.setEmpresaId(e.getEmpresaId());
            r.setEmpleadoId(e.getEmpleadoId());
            r.setModelo(props.modelo());
            r.setDimension((short) props.dimension());
            r.setEmbeddingCifrado(crypto.cifrar(vectores.get(i), asociado));
            r.setCalidad(p.calidad() == null ? null : BigDecimal.valueOf(p.calidad()).setScale(3, RoundingMode.HALF_UP));
            r.setAngulo(p.angulo());
            r.setOrigen("ALTA");
            r.setDispositivoId(d.dispositivoId());
            rostroRepository.save(r);
        }
        rostroRepository.flush();

        Empleado actual = empleadoActivo(e.getEmpleadoId()); // el borrado limpió el contexto
        if (actual.getMetodoChecada() != MetodoChecada.FACIAL) {
            actual.setMetodoChecada(MetodoChecada.FACIAL);
            empleadoRepository.saveAndFlush(actual);
        }
        bitacora.registrar(null, "ALTA_ROSTRO", "empleado", e.getEmpleadoId(), Map.of("plantillas", anteriores),
                Map.of("plantillas", n, "dispositivo", d.codigo(), "modelo", props.modelo()));
    }

    /** Plantillas descifradas de la sucursal de la tablet (viajan por HTTPS; la tablet las guarda cifradas). */
    @Transactional(readOnly = true)
    public PlantillasDto plantillas(DispositivoPrincipal d) {
        // El celular personal solo recibe las plantillas de su dueño (compara 1 a 1).
        List<EmpleadoRostro> rs = rostroRepository.deSucursal(d.sucursalId(), props.modelo()).stream()
                .filter(r -> !d.personal() || d.empleadoId().equals(r.getEmpleadoId()))
                .toList();
        Map<Long, Empleado> empleados = empleadoRepository.findAllById(
                        rs.stream().map(EmpleadoRostro::getEmpleadoId).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(Empleado::getEmpleadoId, x -> x));
        Map<Long, List<String>> porEmpleado = new LinkedHashMap<>();
        for (EmpleadoRostro r : rs) {
            byte[] plano = crypto.descifrar(r.getEmbeddingCifrado(),
                    BiometriaCrypto.asociado(r.getEmpresaId(), r.getEmpleadoId(), r.getModelo()));
            porEmpleado.computeIfAbsent(r.getEmpleadoId(), k -> new ArrayList<>()).add(Base64.getEncoder().encodeToString(plano));
        }
        List<PlantillasDto.Empleado> lista = porEmpleado.entrySet().stream()
                .filter(en -> empleados.containsKey(en.getKey()))
                .map(en -> {
                    Empleado e = empleados.get(en.getKey());
                    return new PlantillasDto.Empleado(e.getEmpleadoId(), e.getNumeroEmpleado(), e.getNombreCompleto(), en.getValue());
                })
                .toList();
        return new PlantillasDto(props.modelo(), props.dimension(), Instant.now(), lista);
    }

    @Transactional(readOnly = true)
    public ConfiguracionKioscoDto configuracion(DispositivoPrincipal d) {
        String sucursal = sucursalRepository.findById(d.sucursalId()).map(s -> s.getNombre()).orElse(null);
        Empleado dueno = d.personal() ? empleadoRepository.findById(d.empleadoId()).orElse(null) : null;
        return new ConfiguracionKioscoDto(d.codigo(), d.sucursalId(), sucursal, zonas.deSucursal(d.sucursalId()).getId(),
                props.modelo(), props.dimension(), props.umbralCoincidencia(), props.umbralDudoso(),
                props.umbralSuplantacion(), reboteSegundos, 60, 300,
                d.personal() ? "PERSONAL" : d.cuadrilla() ? "CUADRILLA" : "TABLET",
                dueno == null ? null : dueno.getEmpleadoId(),
                dueno == null ? null : dueno.getNumeroEmpleado(),
                dueno == null ? null : dueno.getNombreCompleto(),
                dueno == null ? null : dueno.getMetodoChecada().name(),
                pruebaVida.modo(d.sucursalId()),
                zonaChecado.de(d.sucursalId())
                        .map(z -> new mx.com.checador.kiosco.dto.ZonaKioscoDto(z.latitud(), z.longitud(), z.radioM(), z.modo()))
                        .orElse(null),
                !d.personal() && gafetes.activo(),
                d.personal() || d.cuadrilla() ? null : salidaKiosco.paraTablet());
    }

    public AppVersionDto version() {
        return new AppVersionDto(app.versionCode(), app.versionName(), blancoANull(app.apkUrl()),
                blancoANull(app.apkSha256()), app.obligatoria());
    }

    private EnrolamientoCodigo codigo(String codigo) {
        return codigoRepository.vigente(Hashes.sha256Hex(codigo.trim()), Instant.now())
                .orElseThrow(() -> BusinessException.badRequest("El código no es válido o ya venció. Pide uno nuevo a RH."));
    }

    private Empleado empleadoActivo(Long id) {
        return empleadoRepository.findById(id)
                .filter(x -> Boolean.TRUE.equals(x.getActivo()))
                .orElseThrow(() -> BusinessException.unprocessable("El empleado no está activo."));
    }

    /** Plantillas AUTO que se guardan por empleado (se reemplaza la más vieja). */
    private static final int MAX_AUTO = 5;
    /** Una plantilla AUTO como máximo por empleado cada tanto, para que no la llenen checadas seguidas. */
    private static final Duration ESPACIO_AUTO = Duration.ofHours(20);
    private static final double CALIDAD_MINIMA_AUTO = 0.6;

    /**
     * Aprendizaje: tras una checada facial segura (coincidencia alta, sin sospecha de foto y buena calidad),
     * guarda el vector como plantilla AUTO. Las de ALTA nunca se tocan; las AUTO rotan (máximo {@link #MAX_AUTO}).
     * Va en su propia transacción y nunca afecta la checada: si algo falla, solo no aprende.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void aprender(DispositivoPrincipal d, ChecadaFacialRequest req) {
        if (req.plantilla() == null || req.plantilla().isBlank()) return;
        if (!props.modelo().equals(req.modelo())) return;
        if (req.similitud() < props.umbralCoincidencia()) return;
        if (req.suplantacion() != null && req.suplantacion() >= props.umbralSuplantacion()) return;
        if (req.calidad() == null || req.calidad() < CALIDAD_MINIMA_AUTO) return;

        List<EmpleadoRostro> actuales = rostroRepository.deEmpleado(req.empleadoId());
        if (actuales.stream().noneMatch(r -> "ALTA".equals(r.getOrigen()))) return; // sin alta no se aprende
        List<EmpleadoRostro> auto = actuales.stream()
                .filter(r -> "AUTO".equals(r.getOrigen()))
                .sorted(Comparator.comparing(EmpleadoRostro::getCreadoEn))
                .toList();
        Instant ahora = Instant.now();
        if (auto.stream().anyMatch(r -> r.getCreadoEn() != null && r.getCreadoEn().isAfter(ahora.minus(ESPACIO_AUTO)))) return;

        byte[] vector = validarEmbedding(req.plantilla());
        if (auto.size() >= MAX_AUTO) {
            rostroRepository.delete(auto.get(0));
        }
        EmpleadoRostro r = new EmpleadoRostro();
        r.setEmpresaId(d.empresaId());
        r.setEmpleadoId(req.empleadoId());
        r.setModelo(props.modelo());
        r.setDimension((short) props.dimension());
        r.setEmbeddingCifrado(crypto.cifrar(vector, BiometriaCrypto.asociado(d.empresaId(), req.empleadoId(), props.modelo())));
        r.setCalidad(BigDecimal.valueOf(req.calidad()).setScale(3, RoundingMode.HALF_UP));
        r.setAngulo("FRENTE");
        r.setOrigen("AUTO");
        r.setDispositivoId(d.dispositivoId());
        rostroRepository.save(r);
    }

    /** Debe ser float32 LE de la dimensión del modelo, sin NaN y con norma cercana a 1. */
    private byte[] validarEmbedding(String base64) {
        byte[] b;
        try {
            b = Base64.getDecoder().decode(base64);
        } catch (IllegalArgumentException e) {
            throw BusinessException.badRequest("Una plantilla no es Base64 válido.");
        }
        if (b.length != props.dimension() * 4) {
            throw BusinessException.badRequest("Una plantilla no tiene la dimensión del modelo (" + props.dimension() + ").");
        }
        ByteBuffer bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
        double suma = 0;
        for (int i = 0; i < props.dimension(); i++) {
            float v = bb.getFloat();
            if (Float.isNaN(v) || Float.isInfinite(v)) {
                throw BusinessException.badRequest("Una plantilla tiene valores inválidos.");
            }
            suma += v * v;
        }
        double norma = Math.sqrt(suma);
        if (norma < 0.9 || norma > 1.1) {
            throw BusinessException.badRequest("Una plantilla no está normalizada.");
        }
        return b;
    }

    private static String blancoANull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
