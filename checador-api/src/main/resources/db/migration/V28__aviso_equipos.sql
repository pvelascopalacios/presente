-- =====================================================================
-- Checador · V28 aviso de equipos sin conexión
--   · aviso_preferencia.equipos: NULL = lo de su rol (encendido para administradores, apagado para los demás);
--     true/false = lo que eligió el usuario. equipos_minutos: tras cuánto tiempo sin reportar se avisa.
--   · dispositivo.conectado_desde: cuándo volvió a reportar tras más de 5 minutos callado
--     (sirve para decir "volvió a las 8:19, 47 min sin conexión").
--   · dispositivo.bateria_baja_desde: cuándo bajó de 15 %; se limpia al pasar de 30 % (así no se avisa
--     cada vez que oscila entre 14 y 16).
-- Lo enviado se lleva en aviso_enviado: EQC (cayó), EQR (regresó) y BAT (batería baja).
-- =====================================================================

ALTER TABLE aviso_preferencia
    ADD COLUMN equipos         boolean,
    ADD COLUMN equipos_minutos smallint NOT NULL DEFAULT 30 CHECK (equipos_minutos IN (15, 30, 60, 120));

ALTER TABLE dispositivo
    ADD COLUMN conectado_desde    timestamptz,
    ADD COLUMN bateria_baja_desde timestamptz;

-- La baja desde el correo ahora también apaga este aviso.
CREATE OR REPLACE FUNCTION aviso_baja(p_token text, p_tipo text, p_confirmar boolean)
    RETURNS TABLE (empresa text, correo text)
    LANGUAGE plpgsql VOLATILE SECURITY DEFINER
    SET search_path = public
AS $$
BEGIN
    IF p_token IS NULL OR length(p_token) <> 48 THEN
        RETURN;
    END IF;
    IF p_confirmar THEN
        UPDATE aviso_preferencia ap
           SET resumen_dia = CASE WHEN p_tipo IN ('RESUMEN_DIA', 'TODOS') THEN false ELSE ap.resumen_dia END,
               extra       = CASE WHEN p_tipo IN ('EXTRA', 'TODOS')       THEN false ELSE ap.extra END,
               solicitudes = CASE WHEN p_tipo IN ('SOLICITUDES', 'TODOS') THEN false ELSE ap.solicitudes END,
               semanal     = CASE WHEN p_tipo IN ('SEMANAL', 'TODOS')     THEN false ELSE ap.semanal END,
               equipos     = CASE WHEN p_tipo IN ('EQUIPOS', 'TODOS')     THEN false ELSE ap.equipos END,
               actualizado_en = now()
         WHERE ap.token_baja = p_token;
    END IF;
    RETURN QUERY
        SELECT coalesce(e.nombre_comercial, e.razon_social), u.correo
          FROM aviso_preferencia ap
          JOIN empresa e ON e.empresa_id = ap.empresa_id
          JOIN usuario u ON u.empresa_id = ap.empresa_id AND u.usuario_id = ap.usuario_id
         WHERE ap.token_baja = p_token;
END;
$$;
