-- =====================================================================
-- Checador · V4 reconocimiento facial
-- Plantillas de rostro (dato biométrico) y códigos de enrolamiento.
--
-- Reglas:
--  * La plantilla es un vector numérico cifrado por la aplicación (AES-GCM); no se guarda la foto
--    con la que se calculó.
--  * Solo se puede dar de alta el rostro de un empleado que firmó el acuerdo con consentimiento
--    biométrico (trigger). Al retirar el consentimiento las plantillas se BORRAN, no se ocultan.
-- =====================================================================

CREATE TABLE empleado_rostro (
    empleado_rostro_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id         bigint       NOT NULL REFERENCES empresa (empresa_id),
    empleado_id        bigint       NOT NULL,
    modelo             text         NOT NULL,             -- p. ej. mobilefacenet-192
    dimension          smallint     NOT NULL CHECK (dimension BETWEEN 64 AND 1024),
    embedding_cifrado  bytea        NOT NULL,             -- nonce (12 bytes) + texto cifrado + tag
    calidad            numeric(4,3) CHECK (calidad IS NULL OR calidad BETWEEN 0 AND 1),
    angulo             text,
    origen             text         NOT NULL DEFAULT 'ALTA' CHECK (origen IN ('ALTA', 'AUTO')),
    dispositivo_id     bigint,
    creado_en          timestamptz  NOT NULL DEFAULT now(),
    FOREIGN KEY (empresa_id, empleado_id)    REFERENCES empleado (empresa_id, empleado_id),
    FOREIGN KEY (empresa_id, dispositivo_id) REFERENCES dispositivo (empresa_id, dispositivo_id)
);

CREATE INDEX ix_empleado_rostro_empleado ON empleado_rostro (empresa_id, empleado_id);

CREATE OR REPLACE FUNCTION fn_rostro_requiere_consentimiento() RETURNS trigger
    LANGUAGE plpgsql SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM empleado_acuerdo ea
                   WHERE ea.empleado_id = NEW.empleado_id AND ea.consentimiento_biometrico) THEN
        RAISE EXCEPTION 'SIN_CONSENTIMIENTO_BIOMETRICO' USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END
$$;

CREATE TRIGGER tg_rostro_requiere_consentimiento BEFORE INSERT ON empleado_rostro
    FOR EACH ROW EXECUTE FUNCTION fn_rostro_requiere_consentimiento();

-- Código de 6 dígitos que RH genera en el panel para dar de alta un rostro en la tablet.
CREATE TABLE enrolamiento_codigo (
    enrolamiento_codigo_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id             bigint      NOT NULL REFERENCES empresa (empresa_id),
    empleado_id            bigint      NOT NULL,
    codigo_hash            text        NOT NULL,
    expira_en              timestamptz NOT NULL,
    usado_en               timestamptz,
    dispositivo_id         bigint,
    creado_por             bigint      NOT NULL,
    creado_en              timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (empresa_id, empleado_id)    REFERENCES empleado (empresa_id, empleado_id),
    FOREIGN KEY (empresa_id, dispositivo_id) REFERENCES dispositivo (empresa_id, dispositivo_id),
    FOREIGN KEY (empresa_id, creado_por)     REFERENCES usuario (empresa_id, usuario_id)
);

CREATE INDEX ix_enrolamiento_codigo_hash ON enrolamiento_codigo (empresa_id, codigo_hash) WHERE usado_en IS NULL;

DO $$
DECLARE
    t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['empleado_rostro', 'enrolamiento_codigo']
    LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
        EXECUTE format('CREATE POLICY %I ON %I USING (empresa_id = app_empresa_id()) WITH CHECK (empresa_id = app_empresa_id())',
                       'pol_' || t, t);
    END LOOP;
END
$$;

-- DELETE en empleado_rostro: retirar el consentimiento borra las plantillas.
GRANT SELECT, INSERT, DELETE ON empleado_rostro TO ${app_role};
GRANT SELECT, INSERT, UPDATE ON enrolamiento_codigo TO ${app_role};
