package mx.com.checador.kiosco;

import lombok.RequiredArgsConstructor;
import mx.com.checador.biometria.BiometriaProperties;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.common.Hashes;
import mx.com.checador.domain.acuerdo.AcuerdoVersion;
import mx.com.checador.domain.acuerdo.AcuerdoVersionRepository;
import mx.com.checador.domain.acuerdo.EmpleadoAcuerdo;
import mx.com.checador.domain.acuerdo.EmpleadoAcuerdoRepository;
import mx.com.checador.domain.checada.*;
import mx.com.checador.domain.dispositivo.Dispositivo;
import mx.com.checador.domain.dispositivo.DispositivoRepository;
import mx.com.checador.domain.empleado.Empleado;
import mx.com.checador.domain.empleado.EmpleadoRepository;
import mx.com.checador.domain.empleado.MetodoChecada;
import mx.com.checador.domain.organizacion.SucursalRepository;
import mx.com.checador.jornada.JornadaRecalculo;
import mx.com.checador.kiosco.dto.*;
import mx.com.checador.security.DispositivoPrincipal;
import mx.com.checador.storage.FotoStorage;
import mx.com.checador.tenant.TenantSession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.InetAddress;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class KioscoService {

    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter RUTA_FECHA = DateTimeFormatter.ofPattern("yyyy/MM");
    private static final int MAX_FOTO_BYTES = 2 * 1024 * 1024;

    private final mx.com.checador.horario.TurnoDelDiaService turnoDelDia;
    private final JdbcTemplate jdbcTemplate;
    private final TenantSession tenantSession;
    private final DispositivoRepository dispositivoRepository;
    private final SucursalRepository sucursalRepository;
    private final EmpleadoRepository empleadoRepository;
    private final ChecadaRepository checadaRepository;
    private final AcuerdoVersionRepository acuerdoRepository;
    private final EmpleadoAcuerdoRepository firmaRepository;
    private final PinService pinService;
    private final PuntualidadCalculator puntualidad;
    private final ZonaHorariaService zonas;
    private final FotoStorage fotos;
    private final BitacoraService bitacora;
    private final BiometriaProperties biometria;
    private final JornadaRecalculo jornadaRecalculo;
    private final mx.com.checador.checada.EnteradoService enterados;
    private final PruebaVidaConfig pruebaVidaConfig;
    private final ZonaChecado zonaChecado;
    private final mx.com.checador.checada.ChecadaRechazadaService rechazos;
    private final mx.com.checador.gafete.GafeteService gafetes;

    /** Sin reportar más que esto, el equipo cuenta como sin conexión (igual que en el panel). */
    public static final long MINUTOS_EN_LINEA = 5;
    static final int BATERIA_BAJA = 15;
    static final int BATERIA_RECUPERADA = 30;

    @Value("${checador.kiosco.rebote-segundos:120}")
    private long reboteSegundos;

    @Value("${checador.kiosco.horas-max-turno:20}")
    private long horasMaxTurno;

    /** Código fijo para los revisores de las tiendas (vacío = apagado). Solo vincula en la empresa de demostración. */
    @Value("${checador.revision.codigo:}")
    private String revisionCodigo;

    /** Clave de la empresa de demostración donde entran los revisores. */
    @Value("${checador.revision.empresa:}")
    private String revisionEmpresa;

    // ------------------------------------------------------------------
    // Vinculación y estado
    // ------------------------------------------------------------------

    @Transactional
    public VinculacionDto vincular(VincularRequest req) {
        String token = Hashes.tokenAleatorio();
        List<Map<String, Object>> filas = esCodigoRevision(req.codigo())
                // Revisor de Google Play / App Store: celular de cuadrilla nuevo en la empresa de demostración.
                ? jdbcTemplate.queryForList(
                        "SELECT o_dispositivo_id, o_empresa_id, o_sucursal_id, o_codigo FROM revision_vincular(?, ?, ?, ?)",
                        revisionEmpresa.trim(), Hashes.sha256Hex(token), req.versionApp(), req.equipo())
                : jdbcTemplate.queryForList(
                        "SELECT o_dispositivo_id, o_empresa_id, o_sucursal_id, o_codigo FROM dispositivo_vincular(?, ?, ?)",
                        Hashes.sha256Hex(Hashes.normalizarCodigo(req.codigo())), Hashes.sha256Hex(token), req.versionApp());
        if (filas.isEmpty()) {
            throw BusinessException.badRequest("El código no es válido o ya venció. Genera uno nuevo en el panel.");
        }
        Map<String, Object> f = filas.get(0);
        Long dispositivoId = ((Number) f.get("o_dispositivo_id")).longValue();
        Long sucursalId = ((Number) f.get("o_sucursal_id")).longValue();
        tenantSession.fijar(((Number) f.get("o_empresa_id")).longValue());

        // Celular personal: queda a nombre de su dueño, con la sucursal del empleado.
        Dispositivo disp = dispositivoRepository.findById(dispositivoId).orElseThrow();
        Empleado dueno = null;
        if (disp.getEmpleadoId() != null) {
            dueno = empleadoRepository.findById(disp.getEmpleadoId())
                    .filter(x -> Boolean.TRUE.equals(x.getActivo()))
                    .orElseThrow(() -> BusinessException.unprocessable("El empleado ya no está activo."));
            sucursalId = dueno.getSucursalId();
            if (req.equipo() != null && !req.equipo().isBlank()) {
                disp.setNombre(req.equipo().trim());
                dispositivoRepository.save(disp);
            }
        }

        String sucursal = sucursalRepository.findById(sucursalId).map(s -> s.getNombre()).orElse(null);
        if ("CUADRILLA".equals(disp.getTipo()) && req.equipo() != null && !req.equipo().isBlank()
                && (disp.getNombre() == null || disp.getNombre().isBlank())) {
            disp.setNombre(req.equipo().trim());
            dispositivoRepository.save(disp);
        }
        String modo = disp.getTipo();
        bitacora.registrar(null, "VINCULACION", "dispositivo", dispositivoId, null,
                Map.of("codigo", f.get("o_codigo"), "versionApp", String.valueOf(req.versionApp()), "modo", modo));
        return new VinculacionDto(token, dispositivoId, (String) f.get("o_codigo"), sucursalId, sucursal, modo,
                dueno == null ? null : dueno.getEmpleadoId(),
                dueno == null ? null : dueno.getNumeroEmpleado(),
                dueno == null ? null : dueno.getNombreCompleto());
    }

    /** True solo si el código de revisión está configurado (8 caracteres) y es el que se escribió. */
    private boolean esCodigoRevision(String codigo) {
        if (revisionCodigo == null || revisionEmpresa == null || revisionEmpresa.isBlank()) {
            return false;
        }
        String esperado = Hashes.normalizarCodigo(revisionCodigo);
        if (esperado.length() != 8) {
            return false;
        }
        return java.security.MessageDigest.isEqual(
                esperado.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                Hashes.normalizarCodigo(codigo).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    @Transactional
    public void heartbeat(DispositivoPrincipal d, HeartbeatRequest req) {
        Dispositivo disp = dispositivoRepository.findById(d.dispositivoId())
                .orElseThrow(() -> BusinessException.unauthorized("Dispositivo no encontrado."));
        Instant ahora = Instant.now();
        // Volvió tras más de 5 minutos callado (o primer reporte): desde aquí cuenta como reconectado.
        if (disp.getUltimaConexion() == null
                || Duration.between(disp.getUltimaConexion(), ahora).toMinutes() >= MINUTOS_EN_LINEA) {
            disp.setConectadoDesde(ahora);
        }
        disp.setUltimaConexion(ahora);
        if (req.versionApp() != null) {
            disp.setVersionApp(req.versionApp());
        }
        if (req.bateria() != null) {
            disp.setBateria(req.bateria().shortValue());
            // Batería baja con margen: se marca bajo 15 % y se limpia hasta pasar de 30 % (ya la cargaron).
            if (req.bateria() < BATERIA_BAJA && disp.getBateriaBajaDesde() == null) {
                disp.setBateriaBajaDesde(ahora);
            } else if (req.bateria() > BATERIA_RECUPERADA) {
                disp.setBateriaBajaDesde(null);
            }
        }
        if (req.pendientesCola() != null) {
            disp.setPendientesCola(req.pendientesCola());
        }
        dispositivoRepository.save(disp);
    }

    // ------------------------------------------------------------------
    // Identificación y checada
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public EmpleadoKioscoDto identificar(DispositivoPrincipal d, String numeroEmpleado) {
        Empleado e = empleadoRepository.porNumero(numeroEmpleado.trim())
                .filter(x -> Boolean.TRUE.equals(x.getActivo()))
                .orElseThrow(() -> BusinessException.notFound("No hay un empleado activo con ese número."));
        soloDueno(d, e.getEmpleadoId());
        return new EmpleadoKioscoDto(e.getNumeroEmpleado(), e.getNombreCompleto(), e.getMetodoChecada(),
                acuerdoPendiente(e.getEmpleadoId(), zonas.deSucursal(e.getSucursalId())));
    }

    /**
     * Checada mostrando el gafete. El QR lleva un código secreto: se busca su huella. Si en la foto se vio una
     * cara que claramente no es la del dueño del gafete, la checada se registra pero queda por revisar.
     */
    @Transactional(noRollbackFor = BusinessException.class)
    public ChecadaResultadoDto checarConGafete(DispositivoPrincipal d, mx.com.checador.kiosco.dto.ChecadaGafeteRequest req,
                                               byte[] foto) {
        ZoneId zona = zonas.deSucursal(d.sucursalId());
        Optional<Checada> previa = checadaRepository.porOfflineUuid(req.offlineUuid());
        if (previa.isPresent()) {
            return resultado(previa.get(), zona, true);
        }
        if (d.personal()) {
            throw BusinessException.unprocessable("En el celular personal se checa con rostro o PIN.");
        }
        if (!gafetes.activo()) {
            throw BusinessException.unprocessable("Checar con gafete no está activo. Usa tu rostro o tu PIN.");
        }
        var leido = gafetes.leer(req.qr())
                .orElseThrow(() -> BusinessException.unprocessable("Este gafete no es de esta empresa."));
        if (!leido.vigente()) {
            throw BusinessException.unprocessable("Este gafete ya fue reemplazado. Pide a RH tu credencial nueva.");
        }
        if (!leido.empleadoActivo()) {
            throw BusinessException.unprocessable("Este gafete es de alguien dado de baja.");
        }
        Empleado e = empleadoRepository.findById(leido.empleadoId())
                .orElseThrow(() -> BusinessException.unprocessable("Este gafete no es de esta empresa."));
        List<String> motivos = new ArrayList<>();
        if (req.similitud() != null && req.similitud() < biometria.umbralDudoso()) {
            motivos.add(String.format(java.util.Locale.ROOT,
                    "Gafete de %s, pero la cara de la foto no parece la suya (%.2f)", e.getNombreCompleto(), req.similitud()));
        }
        return registrar(d, e, MetodoRegistro.GAFETE,
                req.similitud() == null ? null : java.math.BigDecimal.valueOf(req.similitud()), motivos,
                req.offlineUuid(), req.tsDispositivo(), req.sinConexion(), foto, zona, req.ubicacion(), null);
    }

    @Transactional(noRollbackFor = BusinessException.class)
    public ChecadaResultadoDto checarConPin(DispositivoPrincipal d, ChecadaKioscoRequest req, byte[] foto) {
        ZoneId zona = zonas.deSucursal(d.sucursalId());

        // Reenvío de una checada ya registrada: se devuelve tal cual.
        Optional<Checada> previa = checadaRepository.porOfflineUuid(req.offlineUuid());
        if (previa.isPresent()) {
            return resultado(previa.get(), zona, true);
        }
        soloDueno(d, req.numeroEmpleado());
        Empleado e = pinService.verificar(req.numeroEmpleado(), req.pin());

        List<String> motivos = new ArrayList<>();
        motivos.add(req.trasPruebaVida() ? "Checada con PIN después de no pasar la prueba de vida" : "Checada con PIN");
        return registrar(d, e, MetodoRegistro.PIN, null, motivos, req.offlineUuid(), req.tsDispositivo(),
                req.sinConexion(), foto, zona, req.ubicacion(), null);
    }

    /**
     * Checada por rostro. La tablet ya comparó contra las plantillas de su sucursal.
     * Similitud alta = automática; dudosa = se registra por revisar; baja = rechazo (la tablet pide PIN).
     */
    @Transactional(noRollbackFor = BusinessException.class)
    public ChecadaResultadoDto checarConRostro(DispositivoPrincipal d, ChecadaFacialRequest req, byte[] foto) {
        ZoneId zona = zonas.deSucursal(d.sucursalId());

        Optional<Checada> previa = checadaRepository.porOfflineUuid(req.offlineUuid());
        if (previa.isPresent()) {
            return resultado(previa.get(), zona, true);
        }
        if (!biometria.modelo().equals(req.modelo())) {
            throw BusinessException.unprocessable("La tablet usa otro modelo de rostro. Actualiza la app.");
        }
        soloDueno(d, req.empleadoId());
        if (req.similitud() < biometria.umbralDudoso()) {
            throw BusinessException.unprocessable("No se reconoció el rostro con suficiente certeza. Usa tu PIN.");
        }
        Empleado e = empleadoRepository.findById(req.empleadoId())
                .filter(x -> Boolean.TRUE.equals(x.getActivo()))
                .orElseThrow(() -> BusinessException.notFound("El empleado reconocido no está activo. Usa tu PIN."));
        if (e.getMetodoChecada() != MetodoChecada.FACIAL) {
            throw BusinessException.unprocessable("Este empleado checa con PIN.");
        }

        List<String> motivos = new ArrayList<>();
        if (req.similitud() < biometria.umbralCoincidencia()) {
            motivos.add(String.format(java.util.Locale.ROOT, "Coincidencia baja (%.2f)", req.similitud()));
        }
        // Si pasó la prueba de vida, la persona hizo el gesto frente a la cámara: el aviso del modelo pasivo sobra.
        if (req.pruebaVida() == null && req.suplantacion() != null && req.suplantacion() >= biometria.umbralSuplantacion()) {
            motivos.add(String.format(java.util.Locale.ROOT, "Posible foto o pantalla (%.2f)", req.suplantacion()));
        }
        // Con "siempre", una checada sin gesto viene de una app sin actualizar: se registra, pero por revisar.
        if (req.pruebaVida() == null && PruebaVidaConfig.SIEMPRE.equals(pruebaVidaConfig.modo(d.sucursalId()))) {
            motivos.add("Sin prueba de vida (actualiza la app del equipo)");
        }
        return registrar(d, e, MetodoRegistro.FACIAL, java.math.BigDecimal.valueOf(req.similitud()), motivos,
                req.offlineUuid(), req.tsDispositivo(), req.sinConexion(), foto, zona, req.ubicacion(), req.pruebaVida());
    }

    /** Pasos comunes: foto, momento, entrada/salida, doble toque y registro inalterable. */
    private ChecadaResultadoDto registrar(DispositivoPrincipal d, Empleado e, MetodoRegistro metodo,
                                          java.math.BigDecimal similitud, List<String> motivos, UUID offlineUuid,
                                          OffsetDateTime tsDispositivo, boolean sinConexion, byte[] foto, ZoneId zona,
                                          UbicacionRequest ubicacion, String pruebaVida) {
        validarJpeg(foto);

        // Momento que cuenta: el del servidor si hay conexión, el de la tablet si se capturó sin conexión.
        Instant ahora = Instant.now();
        Instant tsDisp = tsDispositivo.toInstant();
        Instant tsChecada = sinConexion ? tsDisp : ahora;
        // Mismos límites que el trigger de la base; se validan aquí para responder con un mensaje claro.
        if (tsChecada.isAfter(ahora.plus(Duration.ofMinutes(2)))) {
            throw BusinessException.unprocessable("La hora de la tablet está adelantada. Revisa la fecha y hora del equipo.");
        }
        if (tsChecada.isBefore(ahora.minus(Duration.ofDays(30)))) {
            throw BusinessException.unprocessable("La checada guardada sin conexión tiene más de 30 días; regístrala como corrección.");
        }
        if (!sinConexion && Duration.between(tsDisp, ahora).abs().toMinutes() > 5) {
            motivos.add("Reloj de la tablet desfasado");
        }
        // Celular (personal o de cuadrilla): la ubicación es la evidencia de dónde checó.
        if (d.movil() && ubicacion == null) {
            motivos.add("Checada móvil sin ubicación");
        }
        ZonaChecado.Medicion medicion = null;
        if (d.movil() && ubicacion != null) {
            motivos.addAll(revisarUbicacion(e, ubicacion, tsChecada));
            medicion = revisarZona(d, e, metodo, ubicacion, offlineUuid, tsDispositivo, sinConexion, foto, motivos);
        }
        if (!d.personal() && !e.getSucursalId().equals(d.sucursalId())) {
            motivos.add("Checó en otra sucursal");
        }

        // Entrada o salida, y protección contra doble toque.
        Optional<Checada> ultima = checadaRepository.ultimaValida(e.getEmpleadoId(), tsChecada.plusSeconds(1));
        if (ultima.isPresent()
                && Duration.between(ultima.get().getTsChecada(), tsChecada).abs().getSeconds() < reboteSegundos) {
            return resultado(ultima.get(), zona, true);
        }
        // Turnos de 24 h: la salida llega un día después; el límite sale del turno que tenía al entrar.
        final long limiteHoras = ultima.isPresent() && ultima.get().getTipo() == TipoChecada.ENTRADA
                ? turnoDelDia.horasMaximas(e.getEmpleadoId(), ultima.get().getTsChecada().atZone(zona).toLocalDate(), horasMaxTurno)
                : horasMaxTurno;
        TipoChecada porAlternancia = ultima
                .filter(u -> u.getTipo() == TipoChecada.ENTRADA
                        && Duration.between(u.getTsChecada(), tsChecada).toHours() < limiteHoras)
                .map(u -> TipoChecada.SALIDA)
                .orElse(TipoChecada.ENTRADA);
        // Turno fijo: una "entrada" cerca o después de la hora de salida es en realidad una salida (para RH).
        TipoChecada tipo = porAlternancia;
        if (porAlternancia == TipoChecada.ENTRADA) {
            ZonedDateTime momento = tsChecada.atZone(zona);
            DecisionTipo.HorarioFijo horario = turnoDelDia.resolver(e.getEmpleadoId(), momento.toLocalDate())
                    .map(td -> DecisionTipo.horarioFijo(td.turno(), td.descanso()))
                    .orElse(null);
            DecisionTipo.Decision decision = DecisionTipo.decidir(porAlternancia, horario, momento.toLocalDateTime(),
                    ultima.map(Checada::getTipo).orElse(null),
                    ultima.map(u -> u.getTsChecada().atZone(zona).toLocalDateTime()).orElse(null));
            tipo = decision.tipo();
            if (decision.motivo() != null) {
                motivos.add(decision.motivo());
            }
        }

        // Foto a S3 (la llave usa el uuid: un reenvío sobrescribe la misma foto).
        String llave = "empresa/" + e.getEmpresaId() + "/checadas/"
                + RUTA_FECHA.format(tsChecada.atZone(zona)) + "/" + offlineUuid + ".jpg";
        try {
            fotos.guardarJpeg(llave, foto);
        } catch (RuntimeException ex) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE,
                    "No se pudo guardar la foto. La tablet la reintentará en un momento.");
        }

        // Registro inalterable. La base pone hora del servidor, folio y hash.
        Checada c = new Checada();
        c.setEmpresaId(e.getEmpresaId());
        c.setEmpleadoId(e.getEmpleadoId());
        c.setSucursalId(d.sucursalId());
        c.setDispositivoId(d.dispositivoId());
        c.setTipo(tipo);
        c.setMetodo(metodo);
        c.setTsChecada(tsChecada);
        c.setTsDispositivo(tsDisp);
        c.setSinConexion(sinConexion);
        c.setScoreRostro(similitud);
        c.setPruebaVida(pruebaVida);
        c.setFotoS3Key(llave);
        c.setRequiereRevision(!motivos.isEmpty());
        c.setMotivoRevision(motivos.isEmpty() ? null : String.join("; ", motivos));
        c.setOfflineUuid(offlineUuid);
        c = checadaRepository.saveAndFlush(c);
        if (d.movil() && ubicacion != null) {
            guardarUbicacion(c, ubicacion, medicion);
        }
        // La jornada se recalcula cuando la checada ya quedó confirmada.
        jornadaRecalculo.alConfirmar(c.getEmpleadoId(), c.getTsChecada());
        return resultado(c, zona, false);
    }

    // ------------------------------------------------------------------
    // Acuerdo de registro
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public Optional<AcuerdoKioscoDto> acuerdoVigente(DispositivoPrincipal d) {
        return acuerdoRepository.vigente(LocalDate.now(zonas.deSucursal(d.sucursalId())))
                .map(a -> new AcuerdoKioscoDto(a.getAcuerdoVersionId(), a.getVersion(), a.getTitulo(), a.getTexto(),
                        a.getVigenteDesde()));
    }

    @Transactional(noRollbackFor = BusinessException.class)
    public void firmarAcuerdo(DispositivoPrincipal d, FirmaKioscoRequest req, InetAddress ip, String userAgent) {
        if (!req.aceptaAcuerdo()) {
            throw BusinessException.badRequest("Debes aceptar el acuerdo para firmarlo.");
        }
        if (req.metodoElegido() == MetodoChecada.FACIAL && !req.consentimientoBiometrico()) {
            throw BusinessException.badRequest("Para checar con rostro necesitas dar tu consentimiento; si no, elige PIN.");
        }
        soloDueno(d, req.numeroEmpleado());
        Empleado e = pinService.verificar(req.numeroEmpleado(), req.pin());
        AcuerdoVersion vigente = acuerdoRepository.vigente(LocalDate.now(zonas.deSucursal(d.sucursalId())))
                .orElseThrow(() -> BusinessException.notFound("No hay un acuerdo vigente para firmar."));
        if (!vigente.getAcuerdoVersionId().equals(req.acuerdoVersionId())) {
            throw BusinessException.conflict("El acuerdo cambió. Vuelve a leer la versión vigente.");
        }
        if (firmaRepository.firma(e.getEmpleadoId(), vigente.getAcuerdoVersionId()).isPresent()) {
            throw BusinessException.conflict("Ya firmaste esta versión del acuerdo.");
        }

        EmpleadoAcuerdo f = new EmpleadoAcuerdo();
        f.setEmpresaId(e.getEmpresaId());
        f.setEmpleadoId(e.getEmpleadoId());
        f.setAcuerdoVersionId(vigente.getAcuerdoVersionId());
        f.setMetodoElegido(req.metodoElegido());
        f.setConsentimientoBiometrico(req.consentimientoBiometrico());
        f.setDispositivoId(d.dispositivoId());
        f.setIp(ip);
        f.setUserAgent(userAgent == null ? null : userAgent.substring(0, Math.min(userAgent.length(), 300)));
        f = firmaRepository.saveAndFlush(f);

        if (e.getMetodoChecada() != req.metodoElegido()) {
            e.setMetodoChecada(req.metodoElegido());
            empleadoRepository.save(e);
        }
        bitacora.registrar(null, "FIRMA_ACUERDO", "empleado", e.getEmpleadoId(), null, Map.of(
                "version", vigente.getVersion(), "metodo", req.metodoElegido().name(),
                "consentimientoBiometrico", req.consentimientoBiometrico(), "hashFirma", f.getHashFirma()));
    }

    // ------------------------------------------------------------------

    /** En un celular personal solo puede checar (o firmar) su dueño. */
    private void soloDueno(DispositivoPrincipal d, Long empleadoId) {
        if (d.personal() && !d.empleadoId().equals(empleadoId)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "Este celular solo registra las checadas de su dueño.");
        }
    }

    private void soloDueno(DispositivoPrincipal d, String numeroEmpleado) {
        if (d.personal()) {
            Long id = empleadoRepository.porNumero(numeroEmpleado.trim()).map(Empleado::getEmpleadoId).orElse(null);
            soloDueno(d, id);
        }
    }

    /** Más rápido que esto entre dos checadas es un salto imposible (ni en carretera). */
    private static final double VELOCIDAD_MAX_KMH = 200;
    /** Por debajo de esta distancia no se juzga la velocidad: el GPS puede brincar unos cientos de metros. */
    private static final double DISTANCIA_MIN_KM = 5;
    /** Una ubicación tomada más de estos minutos antes de la checada se considera vieja. */
    private static final long UBICACION_VIEJA_MIN = 15;

    /**
     * Señales de ubicación falsa en una checada desde celular. No bloquean: la checada se guarda
     * y pasa a "por revisar". Al empleado no se le dice el motivo.
     */
    private List<String> revisarUbicacion(Empleado e, UbicacionRequest u, Instant tsChecada) {
        List<String> m = new ArrayList<>();
        if (Boolean.TRUE.equals(u.simulada())) {
            m.add("Ubicación falsa: el celular tiene activa una app que inventa la ubicación");
        }
        if (u.tsUbicacion() != null) {
            long min = Duration.between(u.tsUbicacion().toInstant(), tsChecada).toMinutes();
            if (min > UBICACION_VIEJA_MIN) {
                m.add("Ubicación vieja (tomada " + min + " min antes de checar)");
            }
        }
        List<java.util.Map<String, Object>> anterior = jdbcTemplate.queryForList("""
                SELECT u.latitud, u.longitud, c.ts_checada
                FROM checada c
                JOIN checada_ubicacion u ON u.empresa_id = c.empresa_id AND u.checada_id = c.checada_id
                WHERE c.empleado_id = ? AND c.ts_checada < ?
                ORDER BY c.ts_checada DESC
                LIMIT 1
                """, e.getEmpleadoId(), java.sql.Timestamp.from(tsChecada));
        if (!anterior.isEmpty()) {
            java.util.Map<String, Object> a = anterior.get(0);
            double km = distanciaKm(((Number) a.get("latitud")).doubleValue(), ((Number) a.get("longitud")).doubleValue(),
                    u.latitud(), u.longitud());
            Instant antes = instante(a.get("ts_checada"));
            if (antes != null && km >= DISTANCIA_MIN_KM) {
                long min = Math.max(Duration.between(antes, tsChecada).toMinutes(), 1);
                if (km / (min / 60.0) > VELOCIDAD_MAX_KMH) {
                    m.add("Salto imposible: " + Math.round(km) + " km en " + min + " min desde su checada anterior");
                }
            }
        }
        return m;
    }

    private static Instant instante(Object o) {
        if (o instanceof java.sql.Timestamp t) {
            return t.toInstant();
        }
        if (o instanceof OffsetDateTime odt) {
            return odt.toInstant();
        }
        if (o instanceof Instant i) {
            return i;
        }
        return null;
    }

    /** Distancia en línea recta (fórmula del haversine). */
    static double distanciaKm(double lat1, double lon1, double lat2, double lon2) {
        double r = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double h = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * r * Math.asin(Math.min(1, Math.sqrt(h)));
    }

    /**
     * Zona de checado de la sucursal. Fuera de la zona con modo BLOQUEAR y con conexión: no se registra
     * (queda en "No se registraron"). Sin conexión ya pasó: se registra y se marca, como con MARCAR.
     */
    private ZonaChecado.Medicion revisarZona(DispositivoPrincipal d, Empleado e, MetodoRegistro metodo,
                                             UbicacionRequest u, UUID offlineUuid, OffsetDateTime tsDispositivo,
                                             boolean sinConexion, byte[] foto, List<String> motivos) {
        Optional<ZonaChecado.Zona> zona = zonaChecado.de(d.sucursalId());
        if (zona.isEmpty()) {
            return null;
        }
        ZonaChecado.Zona z = zona.get();
        ZonaChecado.Medicion m = ZonaChecado.medir(z, u);
        String lejos = ZonaChecado.distanciaTexto(m.distanciaM());
        if (ZonaChecado.FUERA.equals(m.resultado())) {
            if (ZonaChecado.BLOQUEAR.equals(z.modo()) && !sinConexion) {
                BusinessException ex = BusinessException.unprocessable(
                        "Estás fuera de la sucursal " + z.sucursal() + " (a " + lejos + "). Acércate para checar.");
                rechazos.registrar(d, metodo.name(), offlineUuid, e.getEmpleadoId(), null, tsDispositivo,
                        BusinessException.unprocessable("Intentó checar fuera de la zona de " + z.sucursal() + ": a "
                                + lejos + " (zona de " + z.radioM() + " m)."), foto);
                throw ex;
            }
            motivos.add("Fuera de la zona de " + z.sucursal() + ": a " + lejos + " (zona de " + z.radioM() + " m)");
        } else if (ZonaChecado.IMPRECISA.equals(m.resultado())) {
            motivos.add("Ubicación imprecisa (±" + Math.round(u.precisionM()) + " m): no se pudo validar la zona de "
                    + z.sucursal());
        }
        return m;
    }

    /** Intento que el celular no dejó pasar por estar fuera de la zona (no es checada). */
    @Transactional(readOnly = true)
    public void intentoFueraDeZona(DispositivoPrincipal d, mx.com.checador.kiosco.dto.IntentoZonaRequest req) {
        if (!d.movil()) {
            throw BusinessException.badRequest("Solo los celulares revisan la zona de checado.");
        }
        Long empleadoId = d.personal() ? d.empleadoId() : req.empleadoId();
        String texto = zonaChecado.de(d.sucursalId())
                .map(z -> {
                    ZonaChecado.Medicion m = ZonaChecado.medir(z, req.ubicacion());
                    return "Intentó checar fuera de la zona de " + z.sucursal() + ": a "
                            + ZonaChecado.distanciaTexto(m.distanciaM()) + " (zona de " + z.radioM() + " m).";
                })
                .orElse("Intentó checar fuera de la zona de la sucursal.");
        String ubic = String.format(java.util.Locale.ROOT, " Ubicación %.6f, %.6f", req.ubicacion().latitud(),
                req.ubicacion().longitud())
                + (req.ubicacion().precisionM() == null ? "" : " ±" + Math.round(req.ubicacion().precisionM()) + " m");
        rechazos.registrar(d, "UBICACION", req.offlineUuid(), empleadoId, null, req.tsDispositivo(),
                BusinessException.unprocessable(texto + ubic), null);
    }

    /** Ubicación inalterable, en la misma transacción que la checada, con el resultado de la zona. */
    private void guardarUbicacion(Checada c, UbicacionRequest u, ZonaChecado.Medicion m) {
        String direccion = u.direccion() == null || u.direccion().isBlank() ? null : u.direccion().trim();
        jdbcTemplate.update("""
                INSERT INTO checada_ubicacion (checada_id, empresa_id, latitud, longitud, precision_m, ts_ubicacion,
                                               direccion, simulada, zona, distancia_m, zona_radio_m)
                VALUES (?, ?, round(?::numeric, 6), round(?::numeric, 6), round(?::numeric, 1), ?, ?, ?, ?, round(?::numeric, 1), ?)
                ON CONFLICT (checada_id) DO NOTHING
                """, c.getChecadaId(), c.getEmpresaId(), u.latitud(), u.longitud(), u.precisionM(),
                u.tsUbicacion() == null ? null : java.sql.Timestamp.from(u.tsUbicacion().toInstant()), direccion, u.simulada(),
                m == null ? null : m.resultado(), m == null ? null : m.distanciaM(), m == null ? null : m.radioM());
    }

    private boolean acuerdoPendiente(Long empleadoId, ZoneId zona) {
        return acuerdoRepository.vigente(LocalDate.now(zona))
                .map(a -> firmaRepository.firma(empleadoId, a.getAcuerdoVersionId()).isEmpty())
                .orElse(false);
    }

    private ChecadaResultadoDto resultado(Checada c, ZoneId zona, boolean duplicada) {
        ZonedDateTime local = c.getTsChecada().atZone(zona);
        // Para reconocer el regreso de comida: la salida válida justo antes de esta entrada.
        ZonedDateTime salidaPrevia = c.getTipo() != TipoChecada.ENTRADA ? null
                : checadaRepository.ultimaValida(c.getEmpleadoId(), c.getTsChecada().minusSeconds(1))
                        .filter(x -> x.getTipo() == TipoChecada.SALIDA)
                        .map(x -> x.getTsChecada().atZone(zona))
                        .orElse(null);
        PuntualidadCalculator.Resultado p = puntualidad.calcular(c.getEmpleadoId(), c.getTipo(), local, salidaPrevia);
        // Salida que el servidor dedujo (sin entrada o repetida): la app avisa que RH la revisará.
        String especial = DecisionTipo.puntualidadGuardada(c.getTipo(), c.getMotivoRevision());
        if (especial != null) {
            p = new PuntualidadCalculator.Resultado(especial, null, p.turno());
        }
        String nombre = empleadoRepository.findById(c.getEmpleadoId()).map(Empleado::getNombreCompleto).orElse(null);
        return new ChecadaResultadoDto(c.getFolio(), c.getTipo(), nombre, c.getTsChecada(), HORA.format(local),
                p.puntualidad(), p.minutos(), p.turno(), Boolean.TRUE.equals(c.getRequiereRevision()),
                acuerdoPendiente(c.getEmpleadoId(), zona), duplicada,
                enterados.pendientes(c.getEmpleadoId(), zona), c.getEmpleadoId());
    }

    private static void validarJpeg(byte[] foto) {
        if (foto == null || foto.length == 0) {
            throw BusinessException.badRequest("Falta la foto de evidencia.");
        }
        if (foto.length > MAX_FOTO_BYTES) {
            throw BusinessException.badRequest("La foto pesa más de 2 MB.");
        }
        if (foto.length < 3 || (foto[0] & 0xFF) != 0xFF || (foto[1] & 0xFF) != 0xD8 || (foto[2] & 0xFF) != 0xFF) {
            throw BusinessException.badRequest("La foto debe ser JPEG.");
        }
    }
}
