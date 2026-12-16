-- =====================================================================================
-- V37: planes nuevos, inicio de operación y tablets que siguen checando con el panel en pausa
-- =====================================================================================
-- 1) Plan Negocio (6 a 10 empleados). Los planes que ya tienen las empresas no cambian.
-- 2) Inicio de operación: antes de esa fecha no se guardan jornadas (no cuentan faltas ni salen en
--    reportes). Las checadas se guardan siempre. NULL = desde siempre (como hasta ahora).
-- 3) Suspensión por falta de pago: el panel se bloquea (como hasta ahora), pero las tablets y
--    celulares siguen checando, para que la empresa no se quede sin el registro de jornada.
--    La suspensión a mano (motivo MANUAL) sigue apagando también los equipos.
-- =====================================================================================

-- 1) Plan Negocio
ALTER TABLE empresa_suscripcion DROP CONSTRAINT empresa_suscripcion_plan_check;
ALTER TABLE empresa_suscripcion ADD CONSTRAINT empresa_suscripcion_plan_check
    CHECK (plan IN ('BASICO', 'NEGOCIO', 'PYME', 'EMPRESA'));

-- 2) Inicio de operación
ALTER TABLE empresa ADD COLUMN inicio_operacion date;
COMMENT ON COLUMN empresa.inicio_operacion IS
    'Desde este día se calculan jornadas (faltas, retardos, extra). Antes solo se guardan las checadas. NULL = sin límite.';

-- 3) Equipos activos con el panel en pausa por falta de pago
CREATE OR REPLACE FUNCTION auth_dispositivo_por_token(p_token_hash text)
    RETURNS TABLE (dispositivo_id bigint, empresa_id bigint, sucursal_id bigint, codigo text, activo boolean,
                   empleado_id bigint, tipo text)
    LANGUAGE sql STABLE SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
    SELECT d.dispositivo_id, d.empresa_id, coalesce(m.sucursal_id, d.sucursal_id), d.codigo,
           (d.activo
            AND (e.activo OR s.suspendida_motivo = 'FALTA_PAGO')
            AND (d.empleado_id IS NULL OR (m.activo AND m.checa_movil))),
           d.empleado_id, d.tipo
    FROM dispositivo d
    JOIN empresa e ON e.empresa_id = d.empresa_id
    LEFT JOIN empresa_suscripcion s ON s.empresa_id = d.empresa_id
    LEFT JOIN empleado m ON m.empresa_id = d.empresa_id AND m.empleado_id = d.empleado_id
    WHERE d.token_hash = p_token_hash
$$;

-- La pantalla de entrada del panel dice por qué está en pausa (sin sesión: solo la clave y el motivo).
DROP FUNCTION publico_empresa_por_clave(text);
CREATE FUNCTION publico_empresa_por_clave(p_clave text)
    RETURNS TABLE (clave text, nombre text, activo boolean, pausa_por_pago boolean)
    LANGUAGE sql STABLE SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
    SELECT e.clave, coalesce(e.nombre_comercial, e.razon_social), e.activo,
           (NOT e.activo AND coalesce(s.suspendida_motivo = 'FALTA_PAGO', false))
    FROM empresa e
    LEFT JOIN empresa_suscripcion s ON s.empresa_id = e.empresa_id
    WHERE lower(e.clave) = lower(p_clave)
$$;
REVOKE ALL ON FUNCTION publico_empresa_por_clave(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION publico_empresa_por_clave(text) TO ${app_role};
