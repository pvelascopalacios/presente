package mx.com.checador.domain.seguridad;

public enum Rol {
    ADMIN_RH,
    JEFE_AREA,
    EMPLEADO,
    /** Usuario sombra de un contador externo en esta empresa (ver tabla contador). */
    CONTADOR
}
