-- =====================================================================
-- Checador · V2 autenticación y primer arranque
-- =====================================================================

-- Tokens de renovación. El JWT de renovación lleva su jti; aquí se lleva
-- el control para revocarlo y para detectar reutilización.
CREATE TABLE refresh_token (
    refresh_token_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id       bigint      NOT NULL REFERENCES empresa (empresa_id),
    usuario_id       bigint      NOT NULL,
    jti              uuid        NOT NULL UNIQUE,
    expira_en        timestamptz NOT NULL,
    revocado_en      timestamptz,
    reemplazado_por  uuid,
    ip               inet,
    user_agent       text,
    creado_en        timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (empresa_id, usuario_id) REFERENCES usuario (empresa_id, usuario_id)
);

CREATE INDEX ix_refresh_token_usuario ON refresh_token (usuario_id) WHERE revocado_en IS NULL;

ALTER TABLE refresh_token ENABLE ROW LEVEL SECURITY;
CREATE POLICY pol_refresh_token ON refresh_token
    USING (empresa_id = app_empresa_id())
    WITH CHECK (empresa_id = app_empresa_id());

GRANT SELECT, INSERT, UPDATE ON refresh_token TO ${app_role};

-- ---------------------------------------------------------------------
-- Primer arranque: crea la empresa, su matriz y el primer ADMIN_RH.
-- Solo funciona mientras no exista ninguna empresa.
-- ---------------------------------------------------------------------

CREATE OR REPLACE FUNCTION setup_hay_empresas() RETURNS boolean
    LANGUAGE sql STABLE SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
    SELECT EXISTS (SELECT 1 FROM empresa)
$$;

CREATE OR REPLACE FUNCTION setup_inicial(
    p_clave            text,
    p_razon_social     text,
    p_nombre_comercial text,
    p_rfc              text,
    p_zona_horaria     text,
    p_sucursal         text,
    p_correo           text,
    p_password_hash    text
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
    -- Evita que dos peticiones simultáneas creen dos empresas.
    PERFORM pg_advisory_xact_lock(hashtext('checador_setup_inicial'));

    IF EXISTS (SELECT 1 FROM empresa) THEN
        RAISE EXCEPTION 'SETUP_YA_REALIZADO' USING ERRCODE = 'P0001';
    END IF;

    INSERT INTO empresa (clave, razon_social, nombre_comercial, rfc, zona_horaria)
    VALUES (p_clave, p_razon_social, p_nombre_comercial, p_rfc, p_zona_horaria)
    RETURNING empresa_id INTO v_empresa;

    INSERT INTO sucursal (empresa_id, nombre)
    VALUES (v_empresa, p_sucursal)
    RETURNING sucursal_id INTO v_sucursal;

    INSERT INTO usuario (empresa_id, correo, password_hash, rol)
    VALUES (v_empresa, p_correo, p_password_hash, 'ADMIN_RH')
    RETURNING usuario_id INTO v_usuario;

    INSERT INTO bitacora (empresa_id, usuario_id, accion, entidad, entidad_id, despues)
    VALUES (v_empresa, v_usuario, 'SETUP', 'empresa', v_empresa::text,
            jsonb_build_object('clave', p_clave, 'razonSocial', p_razon_social,
                               'sucursal', p_sucursal, 'admin', p_correo));

    RETURN QUERY SELECT v_empresa, v_sucursal, v_usuario;
END
$$;

REVOKE ALL ON FUNCTION setup_hay_empresas() FROM PUBLIC;
REVOKE ALL ON FUNCTION setup_inicial(text, text, text, text, text, text, text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION setup_hay_empresas() TO ${app_role};
GRANT EXECUTE ON FUNCTION setup_inicial(text, text, text, text, text, text, text, text) TO ${app_role};
