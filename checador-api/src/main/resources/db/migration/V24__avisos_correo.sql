-- Avisos por correo para los usuarios del panel.
-- Cada usuario decide qué recibe (aviso_preferencia); aviso_enviado evita mandar dos veces lo mismo.
-- Sin fila de preferencias = no recibe nada.

ALTER TABLE empresa
    ADD COLUMN correo_remitente_nombre text CHECK (correo_remitente_nombre IS NULL OR length(correo_remitente_nombre) <= 80),
    ADD COLUMN correo_responder_a      text CHECK (correo_responder_a IS NULL OR correo_responder_a ~ '^[^@\s]+@[^@\s]+\.[^@\s]+$');

CREATE TABLE aviso_preferencia (
    empresa_id     bigint      NOT NULL REFERENCES empresa (empresa_id),
    usuario_id     bigint      NOT NULL,
    resumen_dia    boolean     NOT NULL DEFAULT false,
    resumen_hora   smallint    NOT NULL DEFAULT 10 CHECK (resumen_hora BETWEEN 5 AND 14),
    resumen_dias   text        NOT NULL DEFAULT 'LUN_SAB' CHECK (resumen_dias IN ('LUN_VIE', 'LUN_SAB', 'TODOS')),
    extra          boolean     NOT NULL DEFAULT false,
    solicitudes    boolean     NOT NULL DEFAULT false,
    semanal        boolean     NOT NULL DEFAULT false,
    -- Liga para darse de baja desde el correo, sin entrar al panel.
    token_baja     text        NOT NULL UNIQUE DEFAULT (replace(gen_random_uuid()::text, '-', '') || left(replace(gen_random_uuid()::text, '-', ''), 16)),
    -- Solo se avisa de alertas y solicitudes que llegaron después de activar el aviso.
    activado_en    timestamptz NOT NULL DEFAULT now(),
    creado_en      timestamptz NOT NULL DEFAULT now(),
    actualizado_en timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (empresa_id, usuario_id),
    FOREIGN KEY (empresa_id, usuario_id) REFERENCES usuario (empresa_id, usuario_id)
);

ALTER TABLE aviso_preferencia ENABLE ROW LEVEL SECURITY;
CREATE POLICY pol_aviso_preferencia ON aviso_preferencia
    USING (empresa_id = app_empresa_id()) WITH CHECK (empresa_id = app_empresa_id());
GRANT SELECT, INSERT, UPDATE ON aviso_preferencia TO ${app_role};

CREATE TABLE aviso_enviado (
    empresa_id bigint      NOT NULL REFERENCES empresa (empresa_id),
    usuario_id bigint      NOT NULL,
    -- DIA:2026-12-03, SEM:2026-W49, ALE:<alerta_id>, INC:<incidencia_id>, ACL:<aclaracion_id>
    clave      text        NOT NULL,
    enviado_en timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (empresa_id, usuario_id, clave),
    FOREIGN KEY (empresa_id, usuario_id) REFERENCES usuario (empresa_id, usuario_id)
);

CREATE INDEX ix_aviso_enviado_fecha ON aviso_enviado (empresa_id, enviado_en);

ALTER TABLE aviso_enviado ENABLE ROW LEVEL SECURITY;
CREATE POLICY pol_aviso_enviado ON aviso_enviado
    USING (empresa_id = app_empresa_id()) WITH CHECK (empresa_id = app_empresa_id());
GRANT SELECT, INSERT, DELETE ON aviso_enviado TO ${app_role};

-- Baja desde la liga del correo: no hay sesión ni empresa fijada, por eso es SECURITY DEFINER.
-- p_tipo: RESUMEN_DIA, EXTRA, SOLICITUDES, SEMANAL o TODOS. Devuelve la empresa y el correo para mostrarlos.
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

REVOKE ALL ON FUNCTION aviso_baja(text, text, boolean) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION aviso_baja(text, text, boolean) TO ${app_role};
