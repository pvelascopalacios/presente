-- =====================================================================
-- Checador · V33 vinculación para los revisores de Google Play y App Store
--   Los revisores necesitan entrar a la app sin pedir un código a RH. Con REVISION_CODIGO
--   configurado en el servidor, ese código fijo (no caduca, se usa varias veces) vincula un
--   celular de cuadrilla nuevo en la empresa de demostración REVISION_EMPRESA, y solo en ella.
--   Sin esas variables, esta función nunca se llama y nada cambia.
-- =====================================================================

CREATE FUNCTION revision_vincular(p_empresa_clave text, p_token_hash text, p_version_app text, p_nombre text)
    RETURNS TABLE (o_dispositivo_id bigint, o_empresa_id bigint, o_sucursal_id bigint, o_codigo text)
    LANGUAGE plpgsql VOLATILE SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
DECLARE
    v_empresa  bigint;
    v_sucursal bigint;
BEGIN
    SELECT e.empresa_id INTO v_empresa FROM empresa e WHERE e.clave = p_empresa_clave AND e.activo;
    IF v_empresa IS NULL THEN
        RETURN;
    END IF;
    SELECT s.sucursal_id INTO v_sucursal
    FROM sucursal s
    WHERE s.empresa_id = v_empresa AND s.activo
    ORDER BY s.sucursal_id
    LIMIT 1;
    IF v_sucursal IS NULL THEN
        RETURN;
    END IF;
    -- Cada revisión es un celular de cuadrilla propio: no se cobra y no desvincula a los demás.
    RETURN QUERY
    INSERT INTO dispositivo (empresa_id, sucursal_id, codigo, nombre, tipo, propiedad,
                             token_hash, vinculado_en, ultima_conexion, version_app)
    VALUES (v_empresa, v_sucursal,
            'REV-' || upper(substr(md5(random()::text || clock_timestamp()::text), 1, 8)),
            left(coalesce(nullif(trim(p_nombre), ''), 'Revisión de tienda'), 60),
            'CUADRILLA', 'PROPIO', p_token_hash, now(), now(), p_version_app)
    RETURNING dispositivo.dispositivo_id, dispositivo.empresa_id, dispositivo.sucursal_id, dispositivo.codigo;
END
$$;

REVOKE ALL ON FUNCTION revision_vincular(text, text, text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION revision_vincular(text, text, text, text) TO ${app_role};
