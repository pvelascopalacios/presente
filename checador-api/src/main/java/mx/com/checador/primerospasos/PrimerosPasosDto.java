package mx.com.checador.primerospasos;

import java.util.List;

/** Avance de la guía de primeros pasos. Se calcula con lo que ya existe; no hay casillas guardadas aparte. */
public record PrimerosPasosDto(int completos, int total, List<Paso> pasos) {

    /** clave: EMPRESA, SUCURSAL, TURNO, EMPLEADOS, EQUIPO, ACUERDO. cantidad: cuántos hay (o 0/1). */
    public record Paso(String clave, boolean completo, long cantidad) {
    }
}
