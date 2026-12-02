package mx.com.checador.domain.jornada;

public enum EstadoJornada {
    COMPLETA,
    EN_CURSO,
    SIN_SALIDA,
    PENDIENTE,
    FALTA,
    DESCANSO,
    FESTIVO,
    DESCANSO_TRABAJADO,
    FESTIVO_TRABAJADO,
    SIN_TURNO,
    INCIDENCIA         // día laborable cubierto por una incidencia aprobada (vacaciones, permiso…)
}
