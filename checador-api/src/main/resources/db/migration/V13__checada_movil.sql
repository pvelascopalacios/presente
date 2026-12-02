-- =====================================================================
-- Checador · V13 checada móvil
--   · empleado.checa_movil: RH permite que el empleado cheque desde su celular.
--   · dispositivo.empleado_id: un celular personal queda ligado a UN empleado (las tablets
--     siguen con empleado_id NULL y no cambian). Un empleado tiene a lo más un celular activo.
--   · checada_ubicacion: dónde se hizo una checada móvil. Se toma solo al momento de checar
--     (nunca se rastrea al trabajador); inalterable como la checada.
-- =====================================================================

ALTER TABLE empleado ADD COLUMN checa_movil boolean NOT NULL DEFAULT false;

ALTER TABLE dispositivo ADD COLUMN empleado_id bigint;
ALTER TABLE dispositivo
    ADD FOREIGN KEY (empresa_id, empleado_id) REFERENCES empleado (empresa_id, empleado_id);
CREATE UNIQUE INDEX ux_dispositivo_personal_activo ON dispositivo (empresa_id, empleado_id)
    WHERE empleado_id IS NOT NULL AND activo;

CREATE TABLE checada_ubicacion (
    checada_id    bigint        PRIMARY KEY,
    empresa_id    bigint        NOT NULL REFERENCES empresa (empresa_id),
    latitud       numeric(9,6)  NOT NULL CHECK (latitud BETWEEN -90 AND 90),
    longitud      numeric(9,6)  NOT NULL CHECK (longitud BETWEEN -180 AND 180),
    precision_m   numeric(8,1)  CHECK (precision_m IS NULL OR precision_m >= 0),
    ts_ubicacion  timestamptz,
    direccion     text          CHECK (direccion IS NULL OR length(direccion) <= 300),
    creado_en     timestamptz   NOT NULL DEFAULT now(),
    FOREIGN KEY (empresa_id, checada_id) REFERENCES checada (empresa_id, checada_id)
);

CREATE TRIGGER tg_checada_ubicacion_inalterable BEFORE UPDATE OR DELETE ON checada_ubicacion
    FOR EACH ROW EXECUTE FUNCTION fn_bloquear_cambios();

ALTER TABLE checada_ubicacion ENABLE ROW LEVEL SECURITY;
CREATE POLICY pol_checada_ubicacion ON checada_ubicacion
    USING (empresa_id = app_empresa_id()) WITH CHECK (empresa_id = app_empresa_id());
GRANT SELECT, INSERT ON checada_ubicacion TO ${app_role};

-- ---------------------------------------------------------------------
-- Autenticación: un celular personal entra solo si el empleado sigue activo y con permiso.
-- Su sucursal es la del empleado en ese momento (si lo cambian de sucursal, lo sigue).
-- ---------------------------------------------------------------------

DROP FUNCTION auth_dispositivo_por_token(text);

CREATE FUNCTION auth_dispositivo_por_token(p_token_hash text)
    RETURNS TABLE (dispositivo_id bigint, empresa_id bigint, sucursal_id bigint, codigo text, activo boolean,
                   empleado_id bigint)
    LANGUAGE sql STABLE SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
    SELECT d.dispositivo_id, d.empresa_id, coalesce(m.sucursal_id, d.sucursal_id), d.codigo,
           (d.activo AND e.activo AND (d.empleado_id IS NULL OR (m.activo AND m.checa_movil))),
           d.empleado_id
    FROM dispositivo d
    JOIN empresa e ON e.empresa_id = d.empresa_id
    LEFT JOIN empleado m ON m.empresa_id = d.empresa_id AND m.empleado_id = d.empleado_id
    WHERE d.token_hash = p_token_hash
$$;

REVOKE ALL ON FUNCTION auth_dispositivo_por_token(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION auth_dispositivo_por_token(text) TO ${app_role};

-- ---------------------------------------------------------------------
-- La consola cuenta tablets (se rentan); los celulares personales no cuentan.
-- ---------------------------------------------------------------------

CREATE OR REPLACE FUNCTION consola_empresas()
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
           (SELECT count(*) FROM dispositivo x WHERE x.empresa_id = e.empresa_id AND x.activo AND x.empleado_id IS NULL),
           (SELECT max(x.ultima_conexion) FROM dispositivo x WHERE x.empresa_id = e.empresa_id AND x.activo AND x.empleado_id IS NULL),
           (SELECT max(p.fecha) FROM empresa_pago p WHERE p.empresa_id = e.empresa_id),
           (SELECT u.correo FROM usuario u
             WHERE u.empresa_id = e.empresa_id AND u.rol = 'ADMIN_RH' AND u.activo
             ORDER BY u.usuario_id LIMIT 1)
    FROM empresa e
    LEFT JOIN empresa_suscripcion s ON s.empresa_id = e.empresa_id
    ORDER BY lower(coalesce(e.nombre_comercial, e.razon_social))
$$;
