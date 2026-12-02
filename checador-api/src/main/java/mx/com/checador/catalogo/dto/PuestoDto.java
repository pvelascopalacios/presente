package mx.com.checador.catalogo.dto;

import mx.com.checador.domain.organizacion.Puesto;

public record PuestoDto(Long puestoId, String nombre, Boolean activo) {

    public static PuestoDto de(Puesto p) {
        return new PuestoDto(p.getPuestoId(), p.getNombre(), p.getActivo());
    }
}
