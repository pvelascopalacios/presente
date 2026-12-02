-- =====================================================================
-- Checador · V14 celular de cuadrilla y equipos rentados o propios
--   · dispositivo.tipo: TABLET (fija en la entrada), CUADRILLA (celular que va con un equipo de
--     trabajo; checan todos los de su sucursal y guarda ubicación) o PERSONAL (celular de un
--     empleado, V13).
--   · dispositivo.propiedad: RENTA (el proveedor lo renta y se cobra cada mes) o PROPIO (lo compró
--     el cliente). Solo la consola lo cambia. Los celulares personales no se cobran.
--     Los equipos que ya existen quedan como RENTA; la consola avisa si no coincide con lo capturado.
-- =====================================================================

ALTER TABLE dispositivo
    ADD COLUMN tipo text NOT NULL DEFAULT 'TABLET' CHECK (tipo IN ('TABLET', 'CUADRILLA', 'PERSONAL'));
UPDATE dispositivo SET tipo = 'PERSONAL' WHERE empleado_id IS NOT NULL;
ALTER TABLE dispositivo
    ADD CONSTRAINT ck_dispositivo_personal CHECK ((tipo = 'PERSONAL') = (empleado_id IS NOT NULL));

ALTER TABLE dispositivo
    ADD COLUMN propiedad text NOT NULL DEFAULT 'RENTA' CHECK (propiedad IN ('RENTA', 'PROPIO'));

-- ---------------------------------------------------------------------
-- La autenticación devuelve también el tipo (la app decide cómo se comporta).
-- ---------------------------------------------------------------------

DROP FUNCTION auth_dispositivo_por_token(text);

CREATE FUNCTION auth_dispositivo_por_token(p_token_hash text)
    RETURNS TABLE (dispositivo_id bigint, empresa_id bigint, sucursal_id bigint, codigo text, activo boolean,
                   empleado_id bigint, tipo text)
    LANGUAGE sql STABLE SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
    SELECT d.dispositivo_id, d.empresa_id, coalesce(m.sucursal_id, d.sucursal_id), d.codigo,
           (d.activo AND e.activo AND (d.empleado_id IS NULL OR (m.activo AND m.checa_movil))),
           d.empleado_id, d.tipo
    FROM dispositivo d
    JOIN empresa e ON e.empresa_id = d.empresa_id
    LEFT JOIN empleado m ON m.empresa_id = d.empresa_id AND m.empleado_id = d.empleado_id
    WHERE d.token_hash = p_token_hash
$$;

REVOKE ALL ON FUNCTION auth_dispositivo_por_token(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION auth_dispositivo_por_token(text) TO ${app_role};

-- ---------------------------------------------------------------------
-- Consola: equipos activos (tablets y cuadrillas), cuántos rentados y cuántos propios.
-- La renta del mes se calcula con los rentados.
-- ---------------------------------------------------------------------

DROP FUNCTION consola_empresas();

CREATE FUNCTION consola_empresas()
    RETURNS TABLE (
        empresa_id            bigint,
        clave                 text,
        razon_social          text,
        nombre_comercial      text,
        rfc                   text,
        zona_horaria          text,
        activo                boolean,
        creado_en             timestamptz,
        plan                  text,
        tablets_renta         smallint,
        periodicidad          text,
        prueba_hasta          date,
        proximo_cobro         date,
        suspension_automatica boolean,
        dias_gracia           smallint,
        suspendida_motivo     text,
        suspendida_en         timestamptz,
        empleados             bigint,
        sucursales            bigint,
        tablets               bigint,
        tablet_ultima_conexion timestamptz,
        equipos_rentados      bigint,
        equipos_propios       bigint,
        ultimo_pago           date,
        admin_correo          text
    )
    LANGUAGE sql STABLE SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
    SELECT e.empresa_id, e.clave, e.razon_social, e.nombre_comercial, e.rfc, e.zona_horaria, e.activo, e.creado_en,
           s.plan, s.tablets_renta, s.periodicidad, s.prueba_hasta, s.proximo_cobro,
           s.suspension_automatica, s.dias_gracia, s.suspendida_motivo, s.suspendida_en,
           (SELECT count(*) FROM empleado x WHERE x.empresa_id = e.empresa_id AND x.activo),
           (SELECT count(*) FROM sucursal x WHERE x.empresa_id = e.empresa_id AND x.activo),
           (SELECT count(*) FROM dispositivo x WHERE x.empresa_id = e.empresa_id AND x.activo AND x.tipo <> 'PERSONAL'),
           (SELECT max(x.ultima_conexion) FROM dispositivo x WHERE x.empresa_id = e.empresa_id AND x.activo AND x.tipo <> 'PERSONAL'),
           (SELECT count(*) FROM dispositivo x WHERE x.empresa_id = e.empresa_id AND x.activo AND x.tipo <> 'PERSONAL' AND x.propiedad = 'RENTA'),
           (SELECT count(*) FROM dispositivo x WHERE x.empresa_id = e.empresa_id AND x.activo AND x.tipo <> 'PERSONAL' AND x.propiedad = 'PROPIO'),
           (SELECT max(p.fecha) FROM empresa_pago p WHERE p.empresa_id = e.empresa_id),
           (SELECT u.correo FROM usuario u
             WHERE u.empresa_id = e.empresa_id AND u.rol = 'ADMIN_RH' AND u.activo
             ORDER BY u.usuario_id LIMIT 1)
    FROM empresa e
    LEFT JOIN empresa_suscripcion s ON s.empresa_id = e.empresa_id
    ORDER BY lower(coalesce(e.nombre_comercial, e.razon_social))
$$;


REVOKE ALL ON FUNCTION consola_empresas() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION consola_empresas() TO ${app_role};
