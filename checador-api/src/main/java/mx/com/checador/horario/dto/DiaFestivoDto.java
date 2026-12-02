package mx.com.checador.horario.dto;

import mx.com.checador.domain.horario.DiaFestivo;

import java.time.LocalDate;

public record DiaFestivoDto(Long diaFestivoId, LocalDate fecha, String descripcion, Long sucursalId) {

    public static DiaFestivoDto de(DiaFestivo d) {
        return new DiaFestivoDto(d.getDiaFestivoId(), d.getFecha(), d.getDescripcion(), d.getSucursalId());
    }
}
