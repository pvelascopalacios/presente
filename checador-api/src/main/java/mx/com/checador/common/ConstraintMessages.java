package mx.com.checador.common;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Traduce restricciones de PostgreSQL a mensajes para el usuario.
 * Los nombres son los que PostgreSQL asigna (o los que fijamos) en V1/V2.
 */
final class ConstraintMessages {

    private static final Map<String, String> MENSAJES = new LinkedHashMap<>();

    static {
        MENSAJES.put("ux_empleado_nss", "Ese NSS ya lo tiene otro empleado.");
        MENSAJES.put("ux_empleado_curp", "Esa CURP ya la tiene otro empleado.");
        MENSAJES.put("registro_patronal_empresa_id_clave_key", "Ese registro patronal ya está dado de alta.");
        MENSAJES.put("ux_razon_social_rfc", "Ya hay una razón social con ese RFC.");
        MENSAJES.put("ex_empleado_turno_traslape", "El empleado ya tiene un turno asignado en esas fechas.");
        MENSAJES.put("empleado_empresa_id_numero_empleado_key", "Ya existe un empleado con ese número.");
        MENSAJES.put("sucursal_empresa_id_nombre_key", "Ya existe una sucursal con ese nombre.");
        MENSAJES.put("area_empresa_id_nombre_key", "Ya existe un área con ese nombre.");
        MENSAJES.put("puesto_empresa_id_nombre_key", "Ya existe un puesto con ese nombre.");
        MENSAJES.put("turno_empresa_id_nombre_key", "Ya existe un turno con ese nombre.");
        MENSAJES.put("turno_dia_turno_id_dia_semana_key", "Un día de la semana aparece dos veces en el turno.");
        MENSAJES.put("uq_dia_festivo", "Ese día festivo ya está registrado.");
        MENSAJES.put("uq_usuario_correo", "Ese correo ya lo usa otra cuenta.");
        MENSAJES.put("usuario_empleado_id_key", "Ese empleado ya tiene una cuenta del panel.");
        MENSAJES.put("uq_usuario_correo", "Ya existe un usuario con ese correo.");
        MENSAJES.put("usuario_empleado_id_key", "Ese empleado ya tiene usuario.");
        MENSAJES.put("empresa_clave_key", "Esa clave de empresa ya está en uso.");
        MENSAJES.put("empleado_empresa_id_sucursal_id_fkey", "La sucursal no existe.");
        MENSAJES.put("empleado_empresa_id_area_id_fkey", "El área no existe.");
        MENSAJES.put("empleado_empresa_id_puesto_id_fkey", "El puesto no existe.");
        MENSAJES.put("empleado_empresa_id_jefe_id_fkey", "El jefe indicado no existe.");
        MENSAJES.put("area_empresa_id_jefe_empleado_id_fkey", "El jefe de área indicado no existe.");
        MENSAJES.put("empresa_rfc_check", "El RFC no tiene un formato válido.");
        MENSAJES.put("dispositivo_empresa_id_codigo_key", "Ya existe una tablet con ese código.");
        MENSAJES.put("acuerdo_version_empresa_id_version_key", "Ya existe una versión del acuerdo con ese número.");
        MENSAJES.put("empleado_acuerdo_empleado_id_acuerdo_version_id_key", "El empleado ya firmó esa versión del acuerdo.");
        MENSAJES.put("checada_empresa_id_offline_uuid_key", "Esa checada ya estaba registrada.");
        MENSAJES.put("checada_revision_checada_id_key", "Esa checada ya fue revisada.");
        MENSAJES.put("ex_incidencia_traslape", "El empleado ya tiene una incidencia en esas fechas.");
        MENSAJES.put("uq_tipo_incidencia_clave", "Ya existe un tipo de incidencia con esa clave.");
        MENSAJES.put("uq_tipo_incidencia_nombre", "Ya existe un tipo de incidencia con ese nombre.");
        MENSAJES.put("uq_jornada_dia", "La jornada de ese día se está calculando; intenta de nuevo.");
        MENSAJES.put("empresa_clave_check", "La clave solo admite minúsculas, números y guiones (2 a 40).");
    }

    private ConstraintMessages() {
    }

    /** Busca el nombre de alguna restricción conocida en la cadena de causas. */
    static Optional<String> buscar(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            String msg = t.getMessage();
            if (msg == null) {
                continue;
            }
            for (Map.Entry<String, String> e : MENSAJES.entrySet()) {
                if (msg.contains("\"" + e.getKey() + "\"")) {
                    return Optional.of(e.getValue());
                }
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return Optional.empty();
    }
}
