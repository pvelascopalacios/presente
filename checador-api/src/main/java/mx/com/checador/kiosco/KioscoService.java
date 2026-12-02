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

    @Value("${checador.kiosco.rebote-segundos:120}")
    private long reboteSegundos;

    @Value("${checador.kiosco.horas-max-turno:20}")
    private long horasMaxTurno;

    // ------------------------------------------------------------------
    // Vinculación y estado
    // ------------------------------------------------------------------

    @Transactional
    public VinculacionDto vincular(VincularRequest req) {
        String token = Hashes.tokenAleatorio();
        List<Map<String, Object>> filas = jdbcTemplate.queryForList(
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

    @Transactional
    public void heartbeat(DispositivoPrincipal d, HeartbeatRequest req) {
        Dispositivo disp = dispositivoRepository.findById(d.dispositivoId())
                .orElseThrow(() -> BusinessException.unauthorized("Dispositivo no encontrado."));
        disp.setUltimaConexion(Instant.now());
        if (req.versionApp() != null) {
            disp.setVersionApp(req.versionApp());
        }
        if (req.bateria() != null) {
            disp.setBateria(req.bateria().shortValue());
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
        motivos.add("Checada con PIN");
        return registrar(d, e, MetodoRegistro.PIN, null, motivos, req.offlineUuid(), req.tsDispositivo(),
                req.sinConexion(), foto, zona, req.ubicacion());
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
        if (req.suplantacion() != null && req.suplantacion() >= biometria.umbralSuplantacion()) {
            motivos.add(String.format(java.util.Locale.ROOT, "Posible foto o pantalla (%.2f)", req.suplantacion()));
        }
        return registrar(d, e, MetodoRegistro.FACIAL, java.math.BigDecimal.valueOf(req.similitud()), motivos,
                req.offlineUuid(), req.tsDispositivo(), req.sinConexion(), foto, zona, req.ubicacion());
    }

    /** Pasos comunes: foto, momento, entrada/salida, doble toque y registro inalterable. */
    private ChecadaResultadoDto registrar(DispositivoPrincipal d, Empleado e, MetodoRegistro metodo,
                                          java.math.BigDecimal similitud, List<String> motivos, UUID offlineUuid,
                                          OffsetDateTime tsDispositivo, boolean sinConexion, byte[] foto, ZoneId zona,
                                          UbicacionRequest ubicacion) {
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
        if (!d.personal() && !e.getSucursalId().equals(d.sucursalId())) {
            motivos.add("Checó en otra sucursal");
        }

        // Entrada o salida, y protección contra doble toque.
        Optional<Checada> ultima = checadaRepository.ultimaValida(e.getEmpleadoId(), tsChecada.plusSeconds(1));
        if (ultima.isPresent()
                && Duration.between(ultima.get().getTsChecada(), tsChecada).abs().getSeconds() < reboteSegundos) {
            return resultado(ultima.get(), zona, true);
        }
        TipoChecada tipo = ultima
                .filter(u -> u.getTipo() == TipoChecada.ENTRADA
                        && Duration.between(u.getTsChecada(), tsChecada).toHours() < horasMaxTurno)
                .map(u -> TipoChecada.SALIDA)
                .orElse(TipoChecada.ENTRADA);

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
        c.setFotoS3Key(llave);
        c.setRequiereRevision(!motivos.isEmpty());
        c.setMotivoRevision(motivos.isEmpty() ? null : String.join("; ", motivos));
        c.setOfflineUuid(offlineUuid);
        c = checadaRepository.saveAndFlush(c);
        if (d.movil() && ubicacion != null) {
            guardarUbicacion(c, ubicacion);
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

    /** Ubicación inalterable, en la misma transacción que la checada. */
    private void guardarUbicacion(Checada c, UbicacionRequest u) {
        String direccion = u.direccion() == null || u.direccion().isBlank() ? null : u.direccion().trim();
        jdbcTemplate.update("""
                INSERT INTO checada_ubicacion (checada_id, empresa_id, latitud, longitud, precision_m, ts_ubicacion, direccion)
                VALUES (?, ?, round(?::numeric, 6), round(?::numeric, 6), round(?::numeric, 1), ?, ?)
                ON CONFLICT (checada_id) DO NOTHING
                """, c.getChecadaId(), c.getEmpresaId(), u.latitud(), u.longitud(), u.precisionM(),
                u.tsUbicacion() == null ? null : java.sql.Timestamp.from(u.tsUbicacion().toInstant()), direccion);
    }

    private boolean acuerdoPendiente(Long empleadoId, ZoneId zona) {
        return acuerdoRepository.vigente(LocalDate.now(zona))
                .map(a -> firmaRepository.firma(empleadoId, a.getAcuerdoVersionId()).isEmpty())
                .orElse(false);
    }

    private ChecadaResultadoDto resultado(Checada c, ZoneId zona, boolean duplicada) {
        ZonedDateTime local = c.getTsChecada().atZone(zona);
        PuntualidadCalculator.Resultado p = puntualidad.calcular(c.getEmpleadoId(), c.getTipo(), local);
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
