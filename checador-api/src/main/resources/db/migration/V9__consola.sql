-- =====================================================================
-- Checador · V9 consola de administración (dueños del sistema)
--   · plataforma_admin: superadministradores. No pertenecen a ninguna empresa.
--   · empresa_suscripcion: plan, tablets en renta, próximo cobro y suspensión.
--   · empresa_pago: pagos registrados a mano desde la consola (inalterables).
--   · Funciones SECURITY DEFINER para lo único que cruza empresas:
--     listar todas, crear una nueva, revisar si una clave está libre,
--     suspender vencidas y leer el nombre de la empresa por su subdominio.
--   Todo lo demás que hace la consola sobre UNA empresa fija esa empresa
--   (app.empresa_id) y pasa por RLS como cualquier otra petición.
-- =====================================================================

-- ---------------------------------------------------------------------
-- Superadministradores
-- ---------------------------------------------------------------------

CREATE TABLE plataforma_admin (
    admin_id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    correo            text        NOT NULL,
    nombre            text        NOT NULL,
    password_hash     text        NOT NULL,
    activo            boolean     NOT NULL DEFAULT true,
    intentos_fallidos smallint    NOT NULL DEFAULT 0,
    bloqueado_hasta   timestamptz,
    ultimo_acceso     timestamptz,
    creado_en         timestamptz NOT NULL DEFAULT now(),
    actualizado_en    timestamptz NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX uq_plataforma_admin_correo ON plataforma_admin (lower(correo));

CREATE TRIGGER tg_plataforma_admin_actualizado BEFORE UPDATE ON plataforma_admin
    FOR EACH ROW EXECUTE FUNCTION fn_tocar_actualizado_en();

-- Sin RLS a propósito: no es dato de una empresa. Solo el código de la consola la usa.
GRANT SELECT, INSERT, UPDATE ON plataforma_admin TO ${app_role};

-- ---------------------------------------------------------------------
-- Suscripción por empresa (una fila por empresa)
-- ---------------------------------------------------------------------

CREATE TABLE empresa_suscripcion (
    empresa_id            bigint      PRIMARY KEY REFERENCES empresa (empresa_id),
    plan                  text        NOT NULL CHECK (plan IN ('BASICO', 'PYME', 'EMPRESA')),
    tablets_renta         smallint    NOT NULL DEFAULT 1 CHECK (tablets_renta BETWEEN 0 AND 50),
    periodicidad          text        NOT NULL DEFAULT 'MENSUAL' CHECK (periodicidad IN ('MENSUAL', 'ANUAL')),
    prueba_hasta          date,
    proximo_cobro         date        NOT NULL,
    suspension_automatica boolean     NOT NULL DEFAULT true,
    dias_gracia           smallint    NOT NULL DEFAULT 15 CHECK (dias_gracia BETWEEN 0 AND 90),
    suspendida_motivo     text        CHECK (suspendida_motivo IN ('FALTA_PAGO', 'MANUAL')),
    suspendida_en         timestamptz,
    notas                 text,
    creado_en             timestamptz NOT NULL DEFAULT now(),
    actualizado_en        timestamptz NOT NULL DEFAULT now()
);

CREATE TRIGGER tg_empresa_suscripcion_actualizado BEFORE UPDATE ON empresa_suscripcion
    FOR EACH ROW EXECUTE FUNCTION fn_tocar_actualizado_en();

ALTER TABLE empresa_suscripcion ENABLE ROW LEVEL SECURITY;
CREATE POLICY pol_empresa_suscripcion ON empresa_suscripcion
    USING (empresa_id = app_empresa_id())
    WITH CHECK (empresa_id = app_empresa_id());

GRANT SELECT, INSERT, UPDATE ON empresa_suscripcion TO ${app_role};

-- ---------------------------------------------------------------------
-- Pagos (solo se agregan; una corrección es otro pago o una nota)
-- ---------------------------------------------------------------------

CREATE TABLE empresa_pago (
    pago_id     bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id  bigint        NOT NULL REFERENCES empresa (empresa_id),
    fecha       date          NOT NULL,
    monto       numeric(12,2) NOT NULL CHECK (monto > 0),
    concepto    text          NOT NULL CHECK (concepto IN ('MENSUALIDAD', 'ANUALIDAD', 'INSTALACION', 'OTRO')),
    metodo      text          NOT NULL CHECK (metodo IN ('TRANSFERENCIA', 'DEPOSITO', 'EFECTIVO', 'TARJETA', 'OTRO')),
    referencia  text,
    cubre_hasta date,         -- próximo cobro que quedó después de este pago (mensualidad o anualidad)
    admin_id    bigint        REFERENCES plataforma_admin (admin_id),
    creado_en   timestamptz   NOT NULL DEFAULT now()
);

CREATE INDEX ix_empresa_pago_fecha ON empresa_pago (empresa_id, fecha DESC, pago_id DESC);

CREATE TRIGGER tg_empresa_pago_inalterable
    BEFORE UPDATE OR DELETE ON empresa_pago
    FOR EACH ROW EXECUTE FUNCTION fn_bloquear_cambios();

ALTER TABLE empresa_pago ENABLE ROW LEVEL SECURITY;
CREATE POLICY pol_empresa_pago ON empresa_pago
    USING (empresa_id = app_empresa_id())
    WITH CHECK (empresa_id = app_empresa_id());

GRANT SELECT, INSERT ON empresa_pago TO ${app_role};

-- ---------------------------------------------------------------------
-- Suscripción para las empresas que ya existen: plan según sus empleados
-- activos y primer cobro el día 1 del mes siguiente. Se ajusta en la consola.
-- ---------------------------------------------------------------------

INSERT INTO empresa_suscripcion (empresa_id, plan, tablets_renta, proximo_cobro)
SELECT e.empresa_id,
       CASE WHEN c.n <= 5 THEN 'BASICO' WHEN c.n <= 15 THEN 'PYME' ELSE 'EMPRESA' END,
       GREATEST(1, LEAST(50, d.n))::smallint,
       (date_trunc('month', now() AT TIME ZONE e.zona_horaria) + interval '1 month')::date
FROM empresa e
CROSS JOIN LATERAL (SELECT count(*) AS n FROM empleado x WHERE x.empresa_id = e.empresa_id AND x.activo) c
CROSS JOIN LATERAL (SELECT count(*) AS n FROM dispositivo t WHERE t.empresa_id = e.empresa_id AND t.activo) d
ON CONFLICT (empresa_id) DO NOTHING;

-- ---------------------------------------------------------------------
-- Una empresa suspendida sigue recibiendo checadas de sus tablets, así que
-- los procesos diarios (cierre de jornadas, alertas) la siguen recorriendo:
-- al reactivarla todo está al día.
-- ---------------------------------------------------------------------

CREATE OR REPLACE FUNCTION empresas_activas()
    RETURNS SETOF bigint
    LANGUAGE sql STABLE SECURITY DEFINER
    SET search_path = public
AS $$
    SELECT empresa_id FROM empresa ORDER BY empresa_id
$$;

-- ---------------------------------------------------------------------
-- Consola: lista de todas las empresas con sus números.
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
           (SELECT count(*) FROM dispositivo x WHERE x.empresa_id = e.empresa_id AND x.activo),
           (SELECT max(x.ultima_conexion) FROM dispositivo x WHERE x.empresa_id = e.empresa_id AND x.activo),
           (SELECT max(p.fecha) FROM empresa_pago p WHERE p.empresa_id = e.empresa_id),
           (SELECT u.correo FROM usuario u
             WHERE u.empresa_id = e.empresa_id AND u.rol = 'ADMIN_RH' AND u.activo
             ORDER BY u.usuario_id LIMIT 1)
    FROM empresa e
    LEFT JOIN empresa_suscripcion s ON s.empresa_id = e.empresa_id
    ORDER BY lower(coalesce(e.nombre_comercial, e.razon_social))
$$;

CREATE OR REPLACE FUNCTION consola_clave_disponible(p_clave text)
    RETURNS boolean
    LANGUAGE sql STABLE SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
    SELECT NOT EXISTS (SELECT 1 FROM empresa WHERE lower(clave) = lower(p_clave))
$$;

CREATE OR REPLACE FUNCTION consola_correo_disponible(p_correo text)
    RETURNS boolean
    LANGUAGE sql STABLE SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
    SELECT NOT EXISTS (SELECT 1 FROM usuario WHERE lower(correo) = lower(p_correo))
$$;

-- ---------------------------------------------------------------------
-- Consola: alta de empresa con su primera sucursal, suscripción y
-- primer ADMIN_RH (con contraseña temporal). Todo o nada.
-- ---------------------------------------------------------------------

CREATE OR REPLACE FUNCTION consola_crear_empresa(
    p_clave            text,
    p_razon_social     text,
    p_nombre_comercial text,
    p_rfc              text,
    p_zona_horaria     text,
    p_sucursal         text,
    p_direccion        text,
    p_correo           text,
    p_password_hash    text,
    p_plan             text,
    p_tablets          smallint,
    p_periodicidad     text,
    p_prueba_hasta     date,
    p_proximo_cobro    date,
    p_admin_id         bigint
)
    RETURNS TABLE (o_empresa_id bigint, o_sucursal_id bigint, o_usuario_id bigint)
    LANGUAGE plpgsql SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
DECLARE
    v_empresa  bigint;
    v_sucursal bigint;
    v_usuario  bigint;
BEGIN
    IF EXISTS (SELECT 1 FROM empresa WHERE lower(clave) = lower(p_clave)) THEN
        RAISE EXCEPTION 'CLAVE_OCUPADA' USING ERRCODE = 'P0001';
    END IF;
    IF EXISTS (SELECT 1 FROM usuario WHERE lower(correo) = lower(p_correo)) THEN
        RAISE EXCEPTION 'CORREO_OCUPADO' USING ERRCODE = 'P0001';
    END IF;

    INSERT INTO empresa (clave, razon_social, nombre_comercial, rfc, zona_horaria)
    VALUES (lower(p_clave), p_razon_social, p_nombre_comercial, p_rfc, p_zona_horaria)
    RETURNING empresa_id INTO v_empresa;

    INSERT INTO sucursal (empresa_id, nombre, direccion)
    VALUES (v_empresa, p_sucursal, p_direccion)
    RETURNING sucursal_id INTO v_sucursal;

    INSERT INTO usuario (empresa_id, correo, password_hash, rol, debe_cambiar_password)
    VALUES (v_empresa, lower(p_correo), p_password_hash, 'ADMIN_RH', true)
    RETURNING usuario_id INTO v_usuario;

    INSERT INTO empresa_suscripcion (empresa_id, plan, tablets_renta, periodicidad, prueba_hasta, proximo_cobro)
    VALUES (v_empresa, p_plan, p_tablets, p_periodicidad, p_prueba_hasta, p_proximo_cobro);

    INSERT INTO bitacora (empresa_id, usuario_id, accion, entidad, entidad_id, despues)
    VALUES (v_empresa, NULL, 'EMPRESA_ALTA_CONSOLA', 'empresa', v_empresa::text,
            jsonb_build_object('clave', lower(p_clave), 'razonSocial', p_razon_social, 'sucursal', p_sucursal,
                               'admin', lower(p_correo), 'plan', p_plan, 'tablets', p_tablets,
                               'adminConsola', p_admin_id));

    RETURN QUERY SELECT v_empresa, v_sucursal, v_usuario;
END
$$;

-- ---------------------------------------------------------------------
-- Suspensión automática: empresas con el pago vencido más días de gracia.
-- No toca empresas en prueba ni con la suspensión automática apagada.
-- ---------------------------------------------------------------------

CREATE OR REPLACE FUNCTION consola_suspender_vencidas(p_hoy date)
    RETURNS TABLE (o_empresa_id bigint)
    LANGUAGE plpgsql SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
DECLARE
    r record;
BEGIN
    FOR r IN
        SELECT e.empresa_id, s.proximo_cobro, s.dias_gracia
        FROM empresa e
        JOIN empresa_suscripcion s ON s.empresa_id = e.empresa_id
        WHERE e.activo
          AND s.suspension_automatica
          AND (s.prueba_hasta IS NULL OR s.prueba_hasta < p_hoy)
          AND s.proximo_cobro + s.dias_gracia < p_hoy
        FOR UPDATE OF e
    LOOP
        UPDATE empresa SET activo = false WHERE empresa_id = r.empresa_id;
        UPDATE empresa_suscripcion
           SET suspendida_motivo = 'FALTA_PAGO', suspendida_en = now()
         WHERE empresa_id = r.empresa_id;
        INSERT INTO bitacora (empresa_id, usuario_id, accion, entidad, entidad_id, despues)
        VALUES (r.empresa_id, NULL, 'EMPRESA_SUSPENDIDA_AUTO', 'empresa', r.empresa_id::text,
                jsonb_build_object('proximoCobro', r.proximo_cobro, 'diasGracia', r.dias_gracia));
        o_empresa_id := r.empresa_id;
        RETURN NEXT;
    END LOOP;
END
$$;

-- ---------------------------------------------------------------------
-- Público: nombre y estado de la empresa por su clave (el subdominio),
-- para mostrarlos en la pantalla de entrar antes de iniciar sesión.
-- ---------------------------------------------------------------------

CREATE OR REPLACE FUNCTION publico_empresa_por_clave(p_clave text)
    RETURNS TABLE (clave text, nombre text, activo boolean)
    LANGUAGE sql STABLE SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
    SELECT e.clave, coalesce(e.nombre_comercial, e.razon_social), e.activo
    FROM empresa e
    WHERE lower(e.clave) = lower(p_clave)
$$;

REVOKE ALL ON FUNCTION consola_empresas() FROM PUBLIC;
REVOKE ALL ON FUNCTION consola_clave_disponible(text) FROM PUBLIC;
REVOKE ALL ON FUNCTION consola_correo_disponible(text) FROM PUBLIC;
REVOKE ALL ON FUNCTION consola_crear_empresa(text, text, text, text, text, text, text, text, text, text, smallint, text, date, date, bigint) FROM PUBLIC;
REVOKE ALL ON FUNCTION consola_suspender_vencidas(date) FROM PUBLIC;
REVOKE ALL ON FUNCTION publico_empresa_por_clave(text) FROM PUBLIC;

GRANT EXECUTE ON FUNCTION consola_empresas() TO ${app_role};
GRANT EXECUTE ON FUNCTION consola_clave_disponible(text) TO ${app_role};
GRANT EXECUTE ON FUNCTION consola_correo_disponible(text) TO ${app_role};
GRANT EXECUTE ON FUNCTION consola_crear_empresa(text, text, text, text, text, text, text, text, text, text, smallint, text, date, date, bigint) TO ${app_role};
GRANT EXECUTE ON FUNCTION consola_suspender_vencidas(date) TO ${app_role};
GRANT EXECUTE ON FUNCTION publico_empresa_por_clave(text) TO ${app_role};
