package mx.com.checador.catalogo.dto;

import mx.com.checador.domain.organizacion.Sucursal;

public record SucursalDto(Long sucursalId, String nombre, String direccion, String zonaHoraria, Boolean activo,
                          Long registroPatronalId, ZonaChecadoDto zona) {

    public static SucursalDto de(Sucursal s) {
        return new SucursalDto(s.getSucursalId(), s.getNombre(), s.getDireccion(), s.getZonaHoraria(), s.getActivo(),
                s.getRegistroPatronalId(), ZonaChecadoDto.de(s));
    }
}
