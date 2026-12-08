package mx.com.checador.reporte.medida;

/**
 * Columnas del "Reporte a tu medida". nivel: en qué tipo de reporte se pueden usar
 * (DIA = un renglón por día, EMPLEADO = un renglón por empleado con totales, AMBOS).
 * encabezado: el que se sugiere en el CSV; el usuario lo puede cambiar.
 */
public enum ColumnaReporte {
    // Empleado
    NUMERO("Número", "Empleado", Nivel.AMBOS, "NUM_EMP"),
    NOMBRE("Nombre completo", "Empleado", Nivel.AMBOS, "NOMBRE"),
    APELLIDO_PATERNO("Apellido paterno", "Empleado", Nivel.AMBOS, "AP_PATERNO"),
    APELLIDO_MATERNO("Apellido materno", "Empleado", Nivel.AMBOS, "AP_MATERNO"),
    NOMBRES("Nombre(s)", "Empleado", Nivel.AMBOS, "NOMBRES"),
    SUCURSAL("Sucursal", "Empleado", Nivel.AMBOS, "SUCURSAL"),
    AREA("Área", "Empleado", Nivel.AMBOS, "DEPTO"),
    PUESTO("Puesto", "Empleado", Nivel.AMBOS, "PUESTO"),
    FECHA_INGRESO("Fecha de ingreso", "Empleado", Nivel.AMBOS, "FECHA_ING"),
    NSS("NSS", "Empleado", Nivel.AMBOS, "NSS"),
    CURP("CURP", "Empleado", Nivel.AMBOS, "CURP"),
    RFC("RFC", "Empleado", Nivel.AMBOS, "RFC"),

    // Patrón
    RAZON_SOCIAL("Razón social", "Patrón", Nivel.AMBOS, "RAZON_SOCIAL"),
    RFC_PATRON("RFC patrón", "Patrón", Nivel.AMBOS, "RFC_PATRON"),
    REGISTRO_PATRONAL("Registro patronal", "Patrón", Nivel.AMBOS, "REG_PATRONAL"),

    // Un renglón por día
    FECHA("Fecha", "Día", Nivel.DIA, "FECHA"),
    DIA_SEMANA("Día de la semana", "Día", Nivel.DIA, "DIA"),
    ESTADO("Estado del día", "Día", Nivel.DIA, "ESTADO"),
    INCIDENCIA("Incidencia", "Día", Nivel.DIA, "INCIDENCIA"),
    TURNO("Turno", "Día", Nivel.DIA, "TURNO"),
    TIPO_JORNADA("Tipo de jornada", "Día", Nivel.DIA, "JORNADA"),
    ENTRADA("Hora de entrada", "Día", Nivel.DIA, "ENTRADA"),
    SALIDA("Hora de salida", "Día", Nivel.DIA, "SALIDA"),
    CHECADAS("Checadas", "Día", Nivel.DIA, "CHECADAS"),
    HORAS_TRABAJADAS("Horas trabajadas", "Tiempos del día", Nivel.DIA, "HRS_TRAB"),
    HORAS_ORDINARIAS("Horas ordinarias", "Tiempos del día", Nivel.DIA, "HRS_ORD"),
    HORAS_EXTRA("Horas extra", "Tiempos del día", Nivel.DIA, "HRS_EXT"),
    MIN_RETARDO("Minutos de retardo", "Tiempos del día", Nivel.DIA, "MIN_RET"),
    MIN_SALIDA_ANTICIPADA("Minutos de salida anticipada", "Tiempos del día", Nivel.DIA, "MIN_ANT"),
    HORAS_DESCANSO_TRABAJADO("Horas en descanso trabajado", "Tiempos del día", Nivel.DIA, "HRS_DESC"),

    // Un renglón por empleado: totales del periodo
    DIAS_TRABAJADOS("Días trabajados", "Totales del periodo", Nivel.EMPLEADO, "DIAS_TRAB"),
    FALTAS("Faltas", "Totales del periodo", Nivel.EMPLEADO, "FALTAS"),
    RETARDOS("Retardos (veces)", "Totales del periodo", Nivel.EMPLEADO, "RETARDOS"),
    TOTAL_MIN_RETARDO("Minutos de retardo", "Totales del periodo", Nivel.EMPLEADO, "MIN_RET"),
    SALIDAS_ANTICIPADAS("Salidas anticipadas (veces)", "Totales del periodo", Nivel.EMPLEADO, "SAL_ANT"),
    DIAS_SIN_SALIDA("Días sin salida", "Totales del periodo", Nivel.EMPLEADO, "SIN_SALIDA"),
    TOTAL_HORAS_TRABAJADAS("Horas trabajadas", "Totales del periodo", Nivel.EMPLEADO, "HRS_TRAB"),
    TOTAL_HORAS_ORDINARIAS("Horas ordinarias", "Totales del periodo", Nivel.EMPLEADO, "HRS_ORD"),
    TOTAL_HORAS_EXTRA("Horas extra", "Totales del periodo", Nivel.EMPLEADO, "HRS_EXT"),
    DOMINGOS_TRABAJADOS("Domingos trabajados", "Totales del periodo", Nivel.EMPLEADO, "DOMINGOS"),
    DESCANSOS_TRABAJADOS("Descansos trabajados", "Totales del periodo", Nivel.EMPLEADO, "DESC_TRAB"),
    FESTIVOS_TRABAJADOS("Festivos trabajados", "Totales del periodo", Nivel.EMPLEADO, "FEST_TRAB"),
    VACACIONES("Días de vacaciones", "Incidencias del periodo", Nivel.EMPLEADO, "VACACIONES"),
    INCAPACIDADES("Días de incapacidad", "Incidencias del periodo", Nivel.EMPLEADO, "INCAPACIDAD"),
    PERMISOS("Días de permiso", "Incidencias del periodo", Nivel.EMPLEADO, "PERMISOS"),
    DIAS_INCIDENCIA("Días con incidencia (todas)", "Incidencias del periodo", Nivel.EMPLEADO, "DIAS_INC");

    public enum Nivel { DIA, EMPLEADO, AMBOS }

    final String titulo;
    final String grupo;
    final Nivel nivel;
    final String encabezado;

    ColumnaReporte(String titulo, String grupo, Nivel nivel, String encabezado) {
        this.titulo = titulo;
        this.grupo = grupo;
        this.nivel = nivel;
        this.encabezado = encabezado;
    }

    boolean sirvePara(Nivel n) {
        return nivel == Nivel.AMBOS || nivel == n;
    }
}
