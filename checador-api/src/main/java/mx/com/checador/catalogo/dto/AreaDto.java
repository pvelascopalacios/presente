package mx.com.checador.catalogo.dto;

import mx.com.checador.domain.organizacion.Area;

public record AreaDto(Long areaId, String nombre, Long jefeEmpleadoId, Boolean activo) {

    public static AreaDto de(Area a) {
        return new AreaDto(a.getAreaId(), a.getNombre(), a.getJefeEmpleadoId(), a.getActivo());
    }
}
