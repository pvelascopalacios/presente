-- =====================================================================
-- Checador · V3 registro electrónico de jornada (LFT art. 132 fr. XXXIV)
-- Dispositivos de kiosco, checadas encadenadas, revisión, correcciones,
-- objeciones y acuerdo de registro.
--
-- Reglas:
--  * checada, checada_revision, acuerdo_version y empleado_acuerdo solo admiten INSERT.
--  * La base pone la hora del servidor, el folio y el hash de cada checada.
--    El hash de cada checada incluye el de la anterior de su empresa: borrar,
--    cambiar o intercalar un registro rompe la cadena y checada_verificar_cadena() lo detecta.
--  * Una corrección nunca modifica una checada: al aprobarse un alta se inserta
--    una checada nueva (metodo CORRECCION); una anulación solo se registra.
-- =====================================================================

-- ---------------------------------------------------------------------
-- Empleado: control de intentos de PIN en el kiosco
-- ---------------------------------------------------------------------

ALTER TABLE empleado
    ADD COLUMN pin_intentos        smallint NOT NULL DEFAULT 0,
    ADD COLUMN pin_bloqueado_hasta timestamptz;

-- ---------------------------------------------------------------------
-- Dispositivos (tablets de kiosco)
-- ---------------------------------------------------------------------

CREATE TABLE dispositivo (
    dispositivo_id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id                bigint      NOT NULL REFERENCES empresa (empresa_id),
    sucursal_id               bigint      NOT NULL,
    codigo                    text        NOT NULL CHECK (codigo ~ '^[A-Z0-9-]{2,20}$'),
    nombre                    text,
    token_hash                text        UNIQUE,      -- SHA-256 del token de la tablet
    codigo_vinculacion_hash   text        UNIQUE,      -- SHA-256 del código de un solo uso
    codigo_vinculacion_expira timestamptz,
    vinculado_en              timestamptz,
    version_app               text,
    ultima_conexion           timestamptz,
    bateria                   smallint    CHECK (bateria IS NULL OR bateria BETWEEN 0 AND 100),
    pendientes_cola           integer     CHECK (pendientes_cola IS NULL OR pendientes_cola >= 0),
    activo                    boolean     NOT NULL DEFAULT true,
    creado_en                 timestamptz NOT NULL DEFAULT now(),
    actualizado_en            timestamptz NOT NULL DEFAULT now(),
    UNIQUE (empresa_id, dispositivo_id),
    UNIQUE (empresa_id, codigo),
    FOREIGN KEY (empresa_id, sucursal_id) REFERENCES sucursal (empresa_id, sucursal_id)
);

CREATE TRIGGER tg_dispositivo_actualizado BEFORE UPDATE ON dispositivo
    FOR EACH ROW EXECUTE FUNCTION fn_tocar_actualizado_en();

-- ---------------------------------------------------------------------
-- Correcciones (se crean antes que checada porque checada las referencia)
-- ---------------------------------------------------------------------

CREATE TABLE checada_correccion (
    checada_correccion_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id            bigint      NOT NULL REFERENCES empresa (empresa_id),
    empleado_id           bigint      NOT NULL,
    tipo                  text        NOT NULL CHECK (tipo IN ('ALTA', 'ANULACION')),
    checada_id            bigint,     -- la checada que se anula (ANULACION)
    tipo_checada          text        CHECK (tipo_checada IN ('ENTRADA', 'SALIDA')), -- ALTA
    ts_propuesto          timestamptz, -- ALTA
    motivo                text        NOT NULL CHECK (length(trim(motivo)) >= 5),
    estado                text        NOT NULL DEFAULT 'SOLICITADA' CHECK (estado IN ('SOLICITADA', 'APROBADA', 'RECHAZADA')),
    solicitado_por        bigint      NOT NULL,
    resuelto_por          bigint,
    resuelto_en           timestamptz,
    comentario_resolucion text,
    creado_en             timestamptz NOT NULL DEFAULT now(),
    UNIQUE (empresa_id, checada_correccion_id),
    FOREIGN KEY (empresa_id, empleado_id)    REFERENCES empleado (empresa_id, empleado_id),
    FOREIGN KEY (empresa_id, solicitado_por) REFERENCES usuario (empresa_id, usuario_id),
    FOREIGN KEY (empresa_id, resuelto_por)   REFERENCES usuario (empresa_id, usuario_id),
    CHECK (tipo <> 'ALTA'      OR (tipo_checada IS NOT NULL AND ts_propuesto IS NOT NULL AND checada_id IS NULL)),
    CHECK (tipo <> 'ANULACION' OR (checada_id IS NOT NULL AND tipo_checada IS NULL AND ts_propuesto IS NULL)),
    CHECK ((estado = 'SOLICITADA') = (resuelto_por IS NULL))
);

CREATE INDEX ix_correccion_estado ON checada_correccion (empresa_id, estado, creado_en DESC);

-- Una corrección resuelta ya no cambia, y ninguna se borra.
CREATE OR REPLACE FUNCTION fn_correccion_resuelta_inalterable() RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'Las correcciones no se borran' USING ERRCODE = 'insufficient_privilege';
    END IF;
    IF OLD.estado <> 'SOLICITADA' THEN
        RAISE EXCEPTION 'La corrección % ya fue resuelta', OLD.checada_correccion_id USING ERRCODE = 'insufficient_privilege';
    END IF;
    IF NEW.empleado_id <> OLD.empleado_id OR NEW.tipo <> OLD.tipo
       OR NEW.checada_id IS DISTINCT FROM OLD.checada_id OR NEW.tipo_checada IS DISTINCT FROM OLD.tipo_checada
       OR NEW.ts_propuesto IS DISTINCT FROM OLD.ts_propuesto OR NEW.motivo <> OLD.motivo
       OR NEW.solicitado_por <> OLD.solicitado_por OR NEW.creado_en <> OLD.creado_en THEN
        RAISE EXCEPTION 'Solo se puede resolver la corrección, no cambiar su contenido' USING ERRCODE = 'insufficient_privilege';
    END IF;
    RETURN NEW;
END
$$;

CREATE TRIGGER tg_correccion_inalterable BEFORE UPDATE OR DELETE ON checada_correccion
    FOR EACH ROW EXECUTE FUNCTION fn_correccion_resuelta_inalterable();

-- ---------------------------------------------------------------------
-- Checadas
-- ---------------------------------------------------------------------

CREATE TABLE checada (
    checada_id        bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id        bigint       NOT NULL REFERENCES empresa (empresa_id),
    empleado_id       bigint       NOT NULL,
    sucursal_id       bigint       NOT NULL,
    dispositivo_id    bigint,      -- NULL en checadas por corrección
    tipo              text         NOT NULL CHECK (tipo IN ('ENTRADA', 'SALIDA')),
    metodo            text         NOT NULL CHECK (metodo IN ('FACIAL', 'PIN', 'CORRECCION')),
    ts_checada        timestamptz  NOT NULL, -- momento que cuenta para la jornada
    ts_dispositivo    timestamptz,           -- reloj de la tablet
    ts_servidor       timestamptz  NOT NULL DEFAULT now(), -- lo fija el trigger
    sin_conexion      boolean      NOT NULL DEFAULT false,
    score_rostro      numeric(5,4) CHECK (score_rostro IS NULL OR score_rostro BETWEEN 0 AND 1),
    foto_s3_key       text,
    requiere_revision boolean      NOT NULL DEFAULT false,
    motivo_revision   text,
    offline_uuid      uuid         NOT NULL,
    correccion_id     bigint,
    folio_num         bigint       NOT NULL DEFAULT 0, -- lo fija el trigger
    folio             text         GENERATED ALWAYS AS ('CHK-' || lpad(folio_num::text, 6, '0')) STORED,
    hash_anterior     text,
    hash              text         NOT NULL DEFAULT '', -- lo fija el trigger
    UNIQUE (empresa_id, checada_id),
    UNIQUE (empresa_id, folio_num),
    UNIQUE (empresa_id, offline_uuid),
    FOREIGN KEY (empresa_id, empleado_id)    REFERENCES empleado (empresa_id, empleado_id),
    FOREIGN KEY (empresa_id, sucursal_id)    REFERENCES sucursal (empresa_id, sucursal_id),
    FOREIGN KEY (empresa_id, dispositivo_id) REFERENCES dispositivo (empresa_id, dispositivo_id),
    FOREIGN KEY (empresa_id, correccion_id)  REFERENCES checada_correccion (empresa_id, checada_correccion_id),
    CHECK ((metodo = 'CORRECCION') = (correccion_id IS NOT NULL)),
    CHECK (metodo = 'CORRECCION' OR dispositivo_id IS NOT NULL),
    CHECK (requiere_revision = (motivo_revision IS NOT NULL))
);

CREATE INDEX ix_checada_empleado_ts ON checada (empresa_id, empleado_id, ts_checada DESC);
CREATE INDEX ix_checada_ts          ON checada (empresa_id, ts_checada);

ALTER TABLE checada_correccion
    ADD FOREIGN KEY (empresa_id, checada_id) REFERENCES checada (empresa_id, checada_id);

-- Formato fijo de fechas para el hash (UTC, microsegundos).
CREATE OR REPLACE FUNCTION fn_ts_hash(ts timestamptz) RETURNS text
    LANGUAGE sql STABLE
AS $$
    SELECT to_char(ts AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"')
$$;

CREATE OR REPLACE FUNCTION checada_hash(
    p_empresa_id bigint, p_folio_num bigint, p_empleado_id bigint, p_tipo text, p_metodo text,
    p_ts_checada timestamptz, p_ts_servidor timestamptz, p_dispositivo_id bigint, p_foto_s3_key text,
    p_offline_uuid uuid, p_correccion_id bigint, p_hash_anterior text
) RETURNS text
    LANGUAGE sql STABLE
AS $$
    SELECT encode(sha256(convert_to(concat_ws('|',
        p_empresa_id::text, p_folio_num::text, p_empleado_id::text, p_tipo, p_metodo,
        fn_ts_hash(p_ts_checada), fn_ts_hash(p_ts_servidor),
        coalesce(p_dispositivo_id::text, ''), coalesce(p_foto_s3_key, ''),
        p_offline_uuid::text, coalesce(p_correccion_id::text, ''),
        coalesce(p_hash_anterior, 'GENESIS')), 'UTF8')), 'hex')
$$;

-- Fija hora del servidor, folio consecutivo y hash encadenado.
-- SECURITY DEFINER: lee la última checada de la empresa sin depender de RLS.
CREATE OR REPLACE FUNCTION fn_checada_antes_insertar() RETURNS trigger
    LANGUAGE plpgsql SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
DECLARE
    v_ultimo_folio bigint;
    v_ultimo_hash  text;
BEGIN
    -- Una checada a la vez por empresa: folio y cadena sin huecos ni bifurcaciones.
    PERFORM pg_advisory_xact_lock(hashtext('checada_cadena'), NEW.empresa_id::integer);

    NEW.ts_servidor := clock_timestamp();

    IF NEW.ts_checada > NEW.ts_servidor + interval '2 minutes' THEN
        RAISE EXCEPTION 'CHECADA_EN_EL_FUTURO' USING ERRCODE = 'check_violation';
    END IF;
    IF NEW.ts_checada < NEW.ts_servidor - interval '30 days' THEN
        RAISE EXCEPTION 'CHECADA_DEMASIADO_ANTIGUA' USING ERRCODE = 'check_violation';
    END IF;

    SELECT folio_num, hash INTO v_ultimo_folio, v_ultimo_hash
    FROM checada
    WHERE empresa_id = NEW.empresa_id
    ORDER BY folio_num DESC
    LIMIT 1;

    NEW.folio_num     := coalesce(v_ultimo_folio, 0) + 1;
    NEW.hash_anterior := v_ultimo_hash;
    NEW.hash          := checada_hash(NEW.empresa_id, NEW.folio_num, NEW.empleado_id, NEW.tipo, NEW.metodo,
                                      NEW.ts_checada, NEW.ts_servidor, NEW.dispositivo_id, NEW.foto_s3_key,
                                      NEW.offline_uuid, NEW.correccion_id, NEW.hash_anterior);
    RETURN NEW;
END
$$;

CREATE TRIGGER tg_checada_antes_insertar BEFORE INSERT ON checada
    FOR EACH ROW EXECUTE FUNCTION fn_checada_antes_insertar();

CREATE TRIGGER tg_checada_inalterable BEFORE UPDATE OR DELETE ON checada
    FOR EACH ROW EXECUTE FUNCTION fn_bloquear_cambios();

-- Recorre la cadena de la empresa actual y reporta el primer registro que no cuadra.
CREATE OR REPLACE FUNCTION checada_verificar_cadena()
    RETURNS TABLE (total bigint, integra boolean, primer_folio_invalido bigint, detalle text)
    LANGUAGE plpgsql STABLE
AS $$
DECLARE
    r              record;
    v_prev_folio   bigint := 0;
    v_prev_hash    text   := NULL;
    v_total        bigint := 0;
BEGIN
    FOR r IN SELECT * FROM checada WHERE empresa_id = app_empresa_id() ORDER BY folio_num LOOP
        v_total := v_total + 1;
        IF r.folio_num <> v_prev_folio + 1 THEN
            RETURN QUERY SELECT v_total, false, r.folio_num, format('Falta el folio %s', v_prev_folio + 1);
            RETURN;
        END IF;
        IF r.hash_anterior IS DISTINCT FROM v_prev_hash THEN
            RETURN QUERY SELECT v_total, false, r.folio_num, 'El hash anterior no coincide con el registro previo';
            RETURN;
        END IF;
        IF r.hash <> checada_hash(r.empresa_id, r.folio_num, r.empleado_id, r.tipo, r.metodo, r.ts_checada,
                                  r.ts_servidor, r.dispositivo_id, r.foto_s3_key, r.offline_uuid,
                                  r.correccion_id, r.hash_anterior) THEN
            RETURN QUERY SELECT v_total, false, r.folio_num, 'El contenido del registro fue alterado';
            RETURN;
        END IF;
        v_prev_folio := r.folio_num;
        v_prev_hash  := r.hash;
    END LOOP;
    RETURN QUERY SELECT v_total, true, NULL::bigint, NULL::text;
END
$$;

-- Decisión de RH sobre una checada marcada para revisión. Una sola por checada.
CREATE TABLE checada_revision (
    checada_revision_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id          bigint      NOT NULL REFERENCES empresa (empresa_id),
    checada_id          bigint      NOT NULL UNIQUE,
    estado              text        NOT NULL CHECK (estado IN ('CONFIRMADA', 'RECHAZADA')),
    comentario          text,
    revisado_por        bigint      NOT NULL,
    creado_en           timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (empresa_id, checada_id)   REFERENCES checada (empresa_id, checada_id),
    FOREIGN KEY (empresa_id, revisado_por) REFERENCES usuario (empresa_id, usuario_id),
    CHECK (estado = 'CONFIRMADA' OR length(trim(coalesce(comentario, ''))) >= 5)
);

CREATE TRIGGER tg_checada_revision_inalterable BEFORE UPDATE OR DELETE ON checada_revision
    FOR EACH ROW EXECUTE FUNCTION fn_bloquear_cambios();

-- El empleado objeta un registro suyo (se captura desde el portal en una fase posterior).
CREATE TABLE checada_objecion (
    checada_objecion_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id          bigint      NOT NULL REFERENCES empresa (empresa_id),
    checada_id          bigint      NOT NULL,
    empleado_id         bigint      NOT NULL,
    comentario          text        NOT NULL CHECK (length(trim(comentario)) >= 5),
    estado              text        NOT NULL DEFAULT 'ABIERTA' CHECK (estado IN ('ABIERTA', 'ATENDIDA')),
    respuesta           text,
    atendida_por        bigint,
    atendida_en         timestamptz,
    creado_en           timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (empresa_id, checada_id)   REFERENCES checada (empresa_id, checada_id),
    FOREIGN KEY (empresa_id, empleado_id)  REFERENCES empleado (empresa_id, empleado_id),
    FOREIGN KEY (empresa_id, atendida_por) REFERENCES usuario (empresa_id, usuario_id)
);

-- ---------------------------------------------------------------------
-- Acuerdo de registro electrónico (prueba plena, art. 132 fr. XXXIV)
-- ---------------------------------------------------------------------

CREATE TABLE acuerdo_version (
    acuerdo_version_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id         bigint      NOT NULL REFERENCES empresa (empresa_id),
    version            text        NOT NULL,
    titulo             text        NOT NULL,
    texto              text        NOT NULL CHECK (length(texto) >= 50),
    texto_hash         text        NOT NULL DEFAULT '', -- lo fija el trigger
    pdf_s3_key         text,
    vigente_desde      date        NOT NULL,
    creado_por         bigint      NOT NULL,
    creado_en          timestamptz NOT NULL DEFAULT now(),
    UNIQUE (empresa_id, acuerdo_version_id),
    UNIQUE (empresa_id, version),
    FOREIGN KEY (empresa_id, creado_por) REFERENCES usuario (empresa_id, usuario_id)
);

CREATE OR REPLACE FUNCTION fn_acuerdo_version_antes_insertar() RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    NEW.texto_hash := encode(sha256(convert_to(NEW.texto, 'UTF8')), 'hex');
    NEW.creado_en  := clock_timestamp();
    RETURN NEW;
END
$$;

CREATE TRIGGER tg_acuerdo_version_antes_insertar BEFORE INSERT ON acuerdo_version
    FOR EACH ROW EXECUTE FUNCTION fn_acuerdo_version_antes_insertar();
CREATE TRIGGER tg_acuerdo_version_inalterable BEFORE UPDATE OR DELETE ON acuerdo_version
    FOR EACH ROW EXECUTE FUNCTION fn_bloquear_cambios();

CREATE TABLE empleado_acuerdo (
    empleado_acuerdo_id       bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id                bigint      NOT NULL REFERENCES empresa (empresa_id),
    empleado_id               bigint      NOT NULL,
    acuerdo_version_id        bigint      NOT NULL,
    metodo_elegido            text        NOT NULL CHECK (metodo_elegido IN ('FACIAL', 'PIN')),
    consentimiento_biometrico boolean     NOT NULL,
    firmado_en                timestamptz NOT NULL DEFAULT now(), -- lo fija el trigger
    dispositivo_id            bigint,
    ip                        inet,
    user_agent                text,
    hash_firma                text        NOT NULL DEFAULT '',     -- lo fija el trigger
    UNIQUE (empleado_id, acuerdo_version_id),
    FOREIGN KEY (empresa_id, empleado_id)        REFERENCES empleado (empresa_id, empleado_id),
    FOREIGN KEY (empresa_id, acuerdo_version_id) REFERENCES acuerdo_version (empresa_id, acuerdo_version_id),
    FOREIGN KEY (empresa_id, dispositivo_id)     REFERENCES dispositivo (empresa_id, dispositivo_id),
    CHECK (metodo_elegido = 'PIN' OR consentimiento_biometrico)
);

CREATE OR REPLACE FUNCTION fn_empleado_acuerdo_antes_insertar() RETURNS trigger
    LANGUAGE plpgsql SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
DECLARE
    v_texto_hash text;
BEGIN
    SELECT texto_hash INTO v_texto_hash FROM acuerdo_version WHERE acuerdo_version_id = NEW.acuerdo_version_id;
    NEW.firmado_en := clock_timestamp();
    NEW.hash_firma := encode(sha256(convert_to(concat_ws('|',
        NEW.empresa_id::text, NEW.empleado_id::text, NEW.acuerdo_version_id::text, v_texto_hash,
        NEW.metodo_elegido, NEW.consentimiento_biometrico::text, fn_ts_hash(NEW.firmado_en),
        coalesce(NEW.dispositivo_id::text, '')), 'UTF8')), 'hex');
    RETURN NEW;
END
$$;

CREATE TRIGGER tg_empleado_acuerdo_antes_insertar BEFORE INSERT ON empleado_acuerdo
    FOR EACH ROW EXECUTE FUNCTION fn_empleado_acuerdo_antes_insertar();
CREATE TRIGGER tg_empleado_acuerdo_inalterable BEFORE UPDATE OR DELETE ON empleado_acuerdo
    FOR EACH ROW EXECUTE FUNCTION fn_bloquear_cambios();

-- ---------------------------------------------------------------------
-- Autenticación de tablets (antes de conocer la empresa)
-- ---------------------------------------------------------------------

CREATE OR REPLACE FUNCTION auth_dispositivo_por_token(p_token_hash text)
    RETURNS TABLE (dispositivo_id bigint, empresa_id bigint, sucursal_id bigint, codigo text, activo boolean)
    LANGUAGE sql STABLE SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
    SELECT d.dispositivo_id, d.empresa_id, d.sucursal_id, d.codigo, (d.activo AND e.activo)
    FROM dispositivo d
    JOIN empresa e ON e.empresa_id = d.empresa_id
    WHERE d.token_hash = p_token_hash
$$;

-- Canjea un código de vinculación vigente por el token de la tablet. Un solo uso.
CREATE OR REPLACE FUNCTION dispositivo_vincular(p_codigo_hash text, p_token_hash text, p_version_app text)
    RETURNS TABLE (o_dispositivo_id bigint, o_empresa_id bigint, o_sucursal_id bigint, o_codigo text)
    LANGUAGE sql VOLATILE SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
    UPDATE dispositivo
    SET token_hash                = p_token_hash,
        codigo_vinculacion_hash   = NULL,
        codigo_vinculacion_expira = NULL,
        vinculado_en              = now(),
        ultima_conexion           = now(),
        version_app               = p_version_app
    WHERE codigo_vinculacion_hash = p_codigo_hash
      AND codigo_vinculacion_expira > now()
      AND activo
    RETURNING dispositivo_id, empresa_id, sucursal_id, codigo
$$;

-- ---------------------------------------------------------------------
-- RLS y permisos
-- ---------------------------------------------------------------------

DO $$
DECLARE
    t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['dispositivo', 'checada_correccion', 'checada', 'checada_revision',
                             'checada_objecion', 'acuerdo_version', 'empleado_acuerdo']
    LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
        EXECUTE format('CREATE POLICY %I ON %I USING (empresa_id = app_empresa_id()) WITH CHECK (empresa_id = app_empresa_id())',
                       'pol_' || t, t);
    END LOOP;
END
$$;

GRANT SELECT, INSERT, UPDATE ON dispositivo, checada_correccion, checada_objecion TO ${app_role};
GRANT SELECT, INSERT         ON checada, checada_revision, acuerdo_version, empleado_acuerdo TO ${app_role};

REVOKE ALL ON FUNCTION auth_dispositivo_por_token(text) FROM PUBLIC;
REVOKE ALL ON FUNCTION dispositivo_vincular(text, text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION auth_dispositivo_por_token(text) TO ${app_role};
GRANT EXECUTE ON FUNCTION dispositivo_vincular(text, text, text) TO ${app_role};
GRANT EXECUTE ON FUNCTION checada_verificar_cadena() TO ${app_role};
GRANT EXECUTE ON FUNCTION checada_hash(bigint, bigint, bigint, text, text, timestamptz, timestamptz, bigint, text, uuid, bigint, text) TO ${app_role};
GRANT EXECUTE ON FUNCTION fn_ts_hash(timestamptz) TO ${app_role};
