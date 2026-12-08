package mx.com.checador.domain.seguridad;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lo que puede hacer un usuario del panel que no es administrador de RH. El administrador los tiene todos;
 * el contador externo conserva su acceso de nómina por rol. En Spring cada uno es la autoridad PERM_&lt;nombre&gt;.
 */
public enum Permiso {
    CHECADAS_VER,
    CHECADAS_PEDIR,
    CHECADAS_CORREGIR,
    CHECADAS_APROBAR,
    INCIDENCIAS_VER,
    INCIDENCIAS_REGISTRAR,
    INCIDENCIAS_APROBAR,
    ACLARACIONES_CONTESTAR,
    EMPLEADOS_VER,
    EMPLEADOS_EDITAR,
    EMPLEADOS_BIOMETRIA,
    EMPLEADOS_PORTAL,
    REPORTES_VER,
    REPORTES_MEDIDA,
    TURNOS_ASIGNAR,
    TABLETS_ADMIN,
    ANALITICA;

    public static final String PREFIJO = "PERM_";

    /** Plantillas: puntos de partida. Si RH cambia algún permiso, el usuario queda como PERSONALIZADO. */
    public static final Map<String, Set<Permiso>> PLANTILLAS;

    static {
        Map<String, Set<Permiso>> m = new LinkedHashMap<>();
        m.put("JEFE_AREA", EnumSet.of(CHECADAS_VER, CHECADAS_PEDIR, INCIDENCIAS_VER, INCIDENCIAS_REGISTRAR,
                EMPLEADOS_VER, REPORTES_VER, ANALITICA));
        m.put("SUPERVISOR", EnumSet.of(CHECADAS_VER, CHECADAS_PEDIR, CHECADAS_CORREGIR, INCIDENCIAS_VER,
                INCIDENCIAS_REGISTRAR, INCIDENCIAS_APROBAR, ACLARACIONES_CONTESTAR, EMPLEADOS_VER, REPORTES_VER,
                TURNOS_ASIGNAR, ANALITICA));
        m.put("CONSULTA", EnumSet.of(CHECADAS_VER, INCIDENCIAS_VER, EMPLEADOS_VER, REPORTES_VER, REPORTES_MEDIDA, ANALITICA));
        PLANTILLAS = Map.copyOf(m);
    }

    public static final List<String> NOMBRES_PLANTILLA = List.of("JEFE_AREA", "SUPERVISOR", "CONSULTA", "PERSONALIZADO");

    /** Lo que un permiso necesita para tener sentido (no se puede corregir una checada que no se ve). */
    public static Set<Permiso> completar(Set<Permiso> elegidos) {
        EnumSet<Permiso> out = elegidos.isEmpty() ? EnumSet.noneOf(Permiso.class) : EnumSet.copyOf(elegidos);
        for (Permiso p : elegidos) {
            switch (p) {
                case CHECADAS_PEDIR, CHECADAS_CORREGIR, CHECADAS_APROBAR, ACLARACIONES_CONTESTAR -> out.add(CHECADAS_VER);
                case INCIDENCIAS_REGISTRAR, INCIDENCIAS_APROBAR -> out.add(INCIDENCIAS_VER);
                case EMPLEADOS_EDITAR, EMPLEADOS_BIOMETRIA, EMPLEADOS_PORTAL, TURNOS_ASIGNAR -> out.add(EMPLEADOS_VER);
                case REPORTES_MEDIDA -> out.add(REPORTES_VER);
                default -> {
                }
            }
        }
        return out;
    }
}
