package mx.com.checador.incidencia;

import lombok.RequiredArgsConstructor;
import mx.com.checador.security.AlcanceService;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.empleado.Empleado;
import mx.com.checador.domain.empleado.EmpleadoRepository;
import mx.com.checador.domain.incidencia.*;
import mx.com.checador.incidencia.dto.AjusteVacacionesRequest;
import mx.com.checador.incidencia.dto.VacacionesDto;
import mx.com.checador.kiosco.ZonaHorariaService;
import mx.com.checador.security.CurrentUserService;
import mx.com.checador.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Saldo de vacaciones según el art. 76 LFT (reforma publicada en el DOF el 27/12/2022, vigente desde 2023):
 * 12 días el primer año, +2 por año hasta 20 al quinto; a partir del sexto, +2 cada 5 años.
 * Validar con el abogado del cliente si la empresa da días adicionales a los de ley.
 */
@Service
@Transactional
@RequiredArgsConstructor
public class VacacionesService {

    private final AlcanceService alcance;
    private final EmpleadoRepository empleadoRepository;
    private final IncidenciaRepository incidenciaRepository;
    private final VacacionesAjusteRepository ajusteRepository;
    private final TipoIncidenciaRepository tipoRepository;
    private final ZonaHorariaService zonas;
    private final CurrentUserService currentUser;
    private final BitacoraService bitacora;

    /** Días de vacaciones que corresponden al cumplir el año de servicio n (n ≥ 1). */
    public static int diasPorAnio(int n) {
        if (n <= 0) {
            return 0;
        }
        if (n <= 5) {
            return 10 + 2 * n;
        }
        return 20 + 2 * ((n - 1) / 5);
    }

    @Transactional(readOnly = true)
    public VacacionesDto saldo(Long empleadoId) {
        alcance.exigir(empleadoId);
        Empleado e = empleado(empleadoId);
        LocalDate hoy = hoy(e);
        int anios = aniosCumplidos(e, hoy);
        List<VacacionesDto.Periodo> periodos = new ArrayList<>();
        int ganados = 0;
        for (int n = 1; n <= anios; n++) {
            int dias = diasPorAnio(n);
            ganados += dias;
            periodos.add(new VacacionesDto.Periodo(n, e.getFechaIngreso().plusYears(n), dias));
        }
        List<VacacionesAjuste> ajustes = ajusteRepository.deEmpleado(empleadoId);
        int sumaAjustes = ajustes.stream().mapToInt(VacacionesAjuste::getDias).sum();
        int tomados = incidenciaRepository.diasDeVacaciones(empleadoId, Incidencia.Estado.APROBADA.name(), 0L);
        int enTramite = incidenciaRepository.diasDeVacaciones(empleadoId, Incidencia.Estado.SOLICITADA.name(), 0L);

        Map<Long, TipoIncidencia> tipos = IncidenciaService.porId(tipoRepository.findAll());
        return new VacacionesDto(e.getEmpleadoId(), e.getNumeroEmpleado(), e.getNombreCompleto(), e.getFechaIngreso(),
                anios, ganados, sumaAjustes, tomados, enTramite, ganados + sumaAjustes - tomados - enTramite,
                e.getFechaIngreso().plusYears(anios + 1L), diasPorAnio(anios + 1), periodos,
                incidenciaRepository.vacacionesDe(empleadoId).stream()
                        .map(i -> IncidenciaService.dto(i, e, tipos.get(i.getTipoIncidenciaId()))).toList(),
                ajustes.stream().map(a -> new VacacionesDto.Ajuste(a.getVacacionesAjusteId(), a.getDias(),
                        a.getMotivo(), a.getCreadoEn())).toList());
    }

    /** Días que todavía puede pedir, sin contar una incidencia (0 = ninguna). */
    @Transactional(readOnly = true)
    public int disponibles(Empleado e, long excepto) {
        int anios = aniosCumplidos(e, hoy(e));
        int ganados = 0;
        for (int n = 1; n <= anios; n++) {
            ganados += diasPorAnio(n);
        }
        int ajustes = ajusteRepository.deEmpleado(e.getEmpleadoId()).stream().mapToInt(VacacionesAjuste::getDias).sum();
        int tomados = incidenciaRepository.diasDeVacaciones(e.getEmpleadoId(), Incidencia.Estado.APROBADA.name(), excepto);
        int enTramite = incidenciaRepository.diasDeVacaciones(e.getEmpleadoId(), Incidencia.Estado.SOLICITADA.name(), excepto);
        return ganados + ajustes - tomados - enTramite;
    }

    public VacacionesDto ajustar(Long empleadoId, AjusteVacacionesRequest req) {
        Empleado e = empleado(empleadoId);
        VacacionesAjuste a = new VacacionesAjuste();
        a.setEmpresaId(TenantContext.require());
        a.setEmpleadoId(e.getEmpleadoId());
        a.setDias(req.dias().shortValue());
        a.setMotivo(req.motivo().trim());
        a.setCreadoPor(currentUser.requerido().usuarioId());
        a = ajusteRepository.saveAndFlush(a);
        bitacora.registrar("AJUSTE", "vacaciones", e.getEmpleadoId(), null,
                Map.of("ajusteId", a.getVacacionesAjusteId(), "dias", req.dias(), "motivo", a.getMotivo(),
                        "registrado", Instant.now().toString()));
        return saldo(empleadoId);
    }

    private static int aniosCumplidos(Empleado e, LocalDate hoy) {
        return hoy.isBefore(e.getFechaIngreso()) ? 0 : Period.between(e.getFechaIngreso(), hoy).getYears();
    }

    private LocalDate hoy(Empleado e) {
        return LocalDate.now(zonas.deSucursal(e.getSucursalId()));
    }

    private Empleado empleado(Long id) {
        return empleadoRepository.findById(id).orElseThrow(() -> BusinessException.notFound("El empleado no existe."));
    }
}
