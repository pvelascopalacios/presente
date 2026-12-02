package mx.com.checador.horario;

import lombok.RequiredArgsConstructor;
import mx.com.checador.bitacora.BitacoraService;
import mx.com.checador.common.BusinessException;
import mx.com.checador.domain.horario.DiaFestivo;
import mx.com.checador.domain.horario.DiaFestivoRepository;
import mx.com.checador.domain.organizacion.SucursalRepository;
import mx.com.checador.horario.dto.DiaFestivoDto;
import mx.com.checador.horario.dto.DiaFestivoRequest;
import mx.com.checador.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Month;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

@Service
@Transactional
@RequiredArgsConstructor
public class DiaFestivoService {

    private final DiaFestivoRepository repository;
    private final SucursalRepository sucursalRepository;
    private final BitacoraService bitacora;

    @Transactional(readOnly = true)
    public List<DiaFestivoDto> listar(int anio) {
        return repository.entre(LocalDate.of(anio, 1, 1), LocalDate.of(anio, 12, 31)).stream()
                .map(DiaFestivoDto::de).toList();
    }

    public DiaFestivoDto crear(DiaFestivoRequest req) {
        if (req.sucursalId() != null && !sucursalRepository.existsById(req.sucursalId())) {
            throw BusinessException.badRequest("La sucursal no existe.");
        }
        DiaFestivo d = nuevo(req.fecha(), req.descripcion().trim(), req.sucursalId());
        d = repository.saveAndFlush(d);
        DiaFestivoDto dto = DiaFestivoDto.de(d);
        bitacora.registrar("ALTA", "dia_festivo", d.getDiaFestivoId(), null, dto);
        return dto;
    }

    public void eliminar(Long id) {
        DiaFestivo d = repository.findById(id).orElseThrow(() -> BusinessException.notFound("El día festivo no existe."));
        DiaFestivoDto antes = DiaFestivoDto.de(d);
        repository.delete(d);
        repository.flush();
        bitacora.registrar("ELIMINACION", "dia_festivo", id, antes, null);
    }

    /**
     * Da de alta los descansos obligatorios del art. 74 LFT para un año (para todas las sucursales),
     * sin duplicar los que ya existan. Los días de elecciones (fr. IX) se agregan a mano cuando apliquen.
     */
    public List<DiaFestivoDto> cargarOficiales(int anio) {
        Set<LocalDate> existentes = new HashSet<>();
        repository.entre(LocalDate.of(anio, 1, 1), LocalDate.of(anio, 12, 31)).stream()
                .filter(d -> d.getSucursalId() == null)
                .forEach(d -> existentes.add(d.getFecha()));

        List<DiaFestivo> nuevos = new ArrayList<>();
        for (Map.Entry<LocalDate, String> e : oficiales(anio).entrySet()) {
            if (!existentes.contains(e.getKey())) {
                nuevos.add(nuevo(e.getKey(), e.getValue(), null));
            }
        }
        List<DiaFestivoDto> creados = repository.saveAllAndFlush(nuevos).stream().map(DiaFestivoDto::de).toList();
        if (!creados.isEmpty()) {
            bitacora.registrar("CARGA_OFICIAL", "dia_festivo", anio, null, creados);
        }
        return creados;
    }

    /** Art. 74 LFT, fracciones I a VIII. */
    static Map<LocalDate, String> oficiales(int anio) {
        Map<LocalDate, String> m = new TreeMap<>();
        m.put(LocalDate.of(anio, 1, 1), "Año Nuevo");
        m.put(enesimoLunes(anio, Month.FEBRUARY, 1), "Aniversario de la Constitución");
        m.put(enesimoLunes(anio, Month.MARCH, 3), "Natalicio de Benito Juárez");
        m.put(LocalDate.of(anio, 5, 1), "Día del Trabajo");
        m.put(LocalDate.of(anio, 9, 16), "Día de la Independencia");
        if ((anio - 2024) % 6 == 0) {
            m.put(LocalDate.of(anio, 10, 1), "Transmisión del Poder Ejecutivo Federal");
        }
        m.put(enesimoLunes(anio, Month.NOVEMBER, 3), "Aniversario de la Revolución");
        m.put(LocalDate.of(anio, 12, 25), "Navidad");
        return m;
    }

    private static LocalDate enesimoLunes(int anio, Month mes, int n) {
        return LocalDate.of(anio, mes, 1).with(TemporalAdjusters.dayOfWeekInMonth(n, DayOfWeek.MONDAY));
    }

    private static DiaFestivo nuevo(LocalDate fecha, String descripcion, Long sucursalId) {
        DiaFestivo d = new DiaFestivo();
        d.setEmpresaId(TenantContext.require());
        d.setFecha(fecha);
        d.setDescripcion(descripcion);
        d.setSucursalId(sucursalId);
        return d;
    }
}
