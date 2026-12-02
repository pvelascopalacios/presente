package mx.com.checador.incidencia.dto;

public record TipoIncidenciaDto(
        Long tipoIncidenciaId,
        String clave,
        String nombre,
        boolean conGoce,
        boolean descuentaVacaciones,
        boolean requiereFolio,
        boolean activo) {
}
