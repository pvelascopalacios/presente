-- =====================================================================
-- Checador · V12 aviso de privacidad, revocación del consentimiento y enterado de correcciones
--   · aviso_privacidad: versiones del aviso integral (LFPDPPP). No se editan: se publica otra.
--     Al publicar, el sistema crea una versión nueva del acuerdo que incluye el aviso, y la tablet
--     pide firmarla (mismo flujo de siempre).
--   · consentimiento_revocacion: el trabajador retira su consentimiento biométrico (pasa a PIN).
--   · correccion_enterado: el trabajador ve en la tablet una corrección de su hora y responde si está
--     de acuerdo. RH aclara los desacuerdos (una sola vez). La respuesta no cambia la corrección.
-- =====================================================================

CREATE TABLE aviso_privacidad (
    aviso_privacidad_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id          bigint      NOT NULL REFERENCES empresa (empresa_id),
    version             integer     NOT NULL CHECK (version >= 1),
    responsable         text        NOT NULL CHECK (length(trim(responsable)) >= 3),
    domicilio           text        NOT NULL CHECK (length(trim(domicilio)) >= 5),
    correo_arco         text        NOT NULL,
    encargado           text        NOT NULL CHECK (length(trim(encargado)) >= 3),
    texto               text        NOT NULL CHECK (length(texto) >= 200),
    texto_hash          text        NOT NULL,
    publicado_por       bigint      NOT NULL,
    publicado_en        timestamptz NOT NULL DEFAULT now(),
    UNIQUE (empresa_id, version),
    UNIQUE (empresa_id, aviso_privacidad_id),
    FOREIGN KEY (empresa_id, publicado_por) REFERENCES usuario (empresa_id, usuario_id)
);

CREATE TRIGGER tg_aviso_privacidad_inalterable BEFORE UPDATE OR DELETE ON aviso_privacidad
    FOR EACH ROW EXECUTE FUNCTION fn_bloquear_cambios();

ALTER TABLE acuerdo_version ADD COLUMN aviso_privacidad_id bigint;
ALTER TABLE acuerdo_version
    ADD FOREIGN KEY (empresa_id, aviso_privacidad_id) REFERENCES aviso_privacidad (empresa_id, aviso_privacidad_id);

CREATE TABLE consentimiento_revocacion (
    consentimiento_revocacion_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id                   bigint      NOT NULL REFERENCES empresa (empresa_id),
    empleado_id                  bigint      NOT NULL,
    fecha_solicitud              date        NOT NULL,
    medio                        text        NOT NULL CHECK (medio IN ('ESCRITO', 'CORREO', 'VERBAL', 'OTRO')),
    nota                         text,
    registrado_por               bigint      NOT NULL,
    registrado_en                timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (empresa_id, empleado_id)    REFERENCES empleado (empresa_id, empleado_id),
    FOREIGN KEY (empresa_id, registrado_por) REFERENCES usuario (empresa_id, usuario_id)
);

CREATE INDEX ix_consentimiento_revocacion_empleado ON consentimiento_revocacion (empleado_id);

CREATE TRIGGER tg_consentimiento_revocacion_inalterable BEFORE UPDATE OR DELETE ON consentimiento_revocacion
    FOR EACH ROW EXECUTE FUNCTION fn_bloquear_cambios();

CREATE TABLE correccion_enterado (
    checada_correccion_id bigint      PRIMARY KEY,
    empresa_id            bigint      NOT NULL REFERENCES empresa (empresa_id),
    empleado_id           bigint      NOT NULL,
    de_acuerdo            boolean     NOT NULL,
    dispositivo_id        bigint,
    respondido_en         timestamptz NOT NULL DEFAULT now(),
    -- Aclaración de RH cuando no está de acuerdo (se fija una sola vez).
    aclaracion            text,
    aclarado_por          bigint,
    aclarado_en           timestamptz,
    FOREIGN KEY (empresa_id, checada_correccion_id) REFERENCES checada_correccion (empresa_id, checada_correccion_id),
    FOREIGN KEY (empresa_id, empleado_id)           REFERENCES empleado (empresa_id, empleado_id),
    FOREIGN KEY (empresa_id, dispositivo_id)        REFERENCES dispositivo (empresa_id, dispositivo_id),
    FOREIGN KEY (empresa_id, aclarado_por)          REFERENCES usuario (empresa_id, usuario_id),
    CHECK ((aclarado_en IS NULL) = (aclarado_por IS NULL)),
    CHECK (aclarado_en IS NULL OR NOT de_acuerdo)
);

CREATE INDEX ix_correccion_enterado_desacuerdo ON correccion_enterado (empresa_id)
    WHERE NOT de_acuerdo AND aclarado_en IS NULL;

-- La respuesta del trabajador no cambia; solo se agrega la aclaración, una vez.
CREATE OR REPLACE FUNCTION fn_enterado_solo_aclaracion() RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'La respuesta del trabajador no se borra' USING ERRCODE = 'insufficient_privilege';
    END IF;
    IF NEW.de_acuerdo IS DISTINCT FROM OLD.de_acuerdo
       OR NEW.respondido_en IS DISTINCT FROM OLD.respondido_en
       OR NEW.empleado_id IS DISTINCT FROM OLD.empleado_id
       OR NEW.dispositivo_id IS DISTINCT FROM OLD.dispositivo_id
       OR OLD.aclarado_en IS NOT NULL THEN
        RAISE EXCEPTION 'La respuesta del trabajador no cambia y la aclaración se registra una sola vez'
            USING ERRCODE = 'insufficient_privilege';
    END IF;
    RETURN NEW;
END
$$;

CREATE TRIGGER tg_enterado_solo_aclaracion BEFORE UPDATE OR DELETE ON correccion_enterado
    FOR EACH ROW EXECUTE FUNCTION fn_enterado_solo_aclaracion();

DO $$
DECLARE
    t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['aviso_privacidad', 'consentimiento_revocacion', 'correccion_enterado']
    LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
        EXECUTE format('CREATE POLICY %I ON %I USING (empresa_id = app_empresa_id()) WITH CHECK (empresa_id = app_empresa_id())',
                       'pol_' || t, t);
    END LOOP;
END
$$;

GRANT SELECT, INSERT         ON aviso_privacidad, consentimiento_revocacion TO ${app_role};
GRANT SELECT, INSERT, UPDATE ON correccion_enterado TO ${app_role};

-- Página pública del aviso vigente de una empresa (sin sesión): solo el texto publicado.
CREATE OR REPLACE FUNCTION publico_aviso_privacidad(p_clave text)
    RETURNS TABLE (empresa text, version integer, texto text, publicado_en timestamptz)
    LANGUAGE sql STABLE SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
    SELECT coalesce(e.nombre_comercial, e.razon_social), a.version, a.texto, a.publicado_en
    FROM empresa e
    JOIN aviso_privacidad a ON a.empresa_id = e.empresa_id
    WHERE e.clave = lower(p_clave)
    ORDER BY a.version DESC
    LIMIT 1
$$;

REVOKE ALL ON FUNCTION publico_aviso_privacidad(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION publico_aviso_privacidad(text) TO ${app_role};

-- Desde cuándo se pide el enterado: las correcciones anteriores a esta versión no se preguntan.
DO $$
BEGIN
    EXECUTE format('CREATE OR REPLACE FUNCTION enterado_desde() RETURNS timestamptz LANGUAGE sql IMMUTABLE AS %L',
                   'SELECT ' || quote_literal(now()::text) || '::timestamptz');
END
$$;

GRANT EXECUTE ON FUNCTION enterado_desde() TO ${app_role};
