-- =====================================================================
-- Portal del empleado (web): cada empleado entra con su número y una
-- contraseña que él mismo crea desde una invitación que le manda RH.
-- Desde ahí consulta sus días y vacaciones, pide incidencias y aclaraciones.
-- =====================================================================

-- ---------------------------------------------------------------------
-- Acceso del empleado al portal. La invitación y la contraseña se guardan
-- solo como hash. Una fila por empleado.
-- ---------------------------------------------------------------------
CREATE TABLE empleado_portal (
    empresa_id         bigint      NOT NULL REFERENCES empresa (empresa_id),
    empleado_id        bigint      NOT NULL,
    password_hash      text,
    invitacion_hash    text,
    invitacion_expira  timestamptz,
    invitado_por       bigint,
    invitado_en        timestamptz,
    activado_en        timestamptz,
    ultimo_acceso      timestamptz,
    intentos_fallidos  smallint    NOT NULL DEFAULT 0,
    bloqueado_hasta    timestamptz,
    activo             boolean     NOT NULL DEFAULT true,
    creado_en          timestamptz NOT NULL DEFAULT now(),
    actualizado_en     timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (empresa_id, empleado_id),
    FOREIGN KEY (empresa_id, empleado_id)  REFERENCES empleado (empresa_id, empleado_id),
    FOREIGN KEY (empresa_id, invitado_por) REFERENCES usuario (empresa_id, usuario_id),
    CHECK ((invitacion_hash IS NULL) = (invitacion_expira IS NULL))
);

CREATE UNIQUE INDEX ux_empleado_portal_invitacion ON empleado_portal (invitacion_hash) WHERE invitacion_hash IS NOT NULL;

CREATE TRIGGER tg_empleado_portal_actualizado BEFORE UPDATE ON empleado_portal
    FOR EACH ROW EXECUTE FUNCTION fn_tocar_actualizado_en();

ALTER TABLE empleado_portal ENABLE ROW LEVEL SECURITY;
CREATE POLICY pol_empleado_portal ON empleado_portal
    USING (empresa_id = app_empresa_id()) WITH CHECK (empresa_id = app_empresa_id());
GRANT SELECT, INSERT, UPDATE ON empleado_portal TO ${app_role};

-- La empresa por su clave (subdominio), para entrar al portal antes de saber de qué empresa es la sesión.
CREATE OR REPLACE FUNCTION portal_empresa_por_clave(p_clave text)
    RETURNS TABLE (empresa_id bigint, nombre text, activo boolean)
    LANGUAGE sql STABLE SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
    SELECT e.empresa_id, coalesce(e.nombre_comercial, e.razon_social), e.activo
    FROM empresa e
    WHERE lower(e.clave) = lower(p_clave)
$$;

REVOKE ALL ON FUNCTION portal_empresa_por_clave(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION portal_empresa_por_clave(text) TO ${app_role};

-- ---------------------------------------------------------------------
-- Incidencias pedidas por el propio empleado: no hay usuario del panel que
-- las solicite, y el empleado puede cancelar las suyas mientras siguen en revisión.
-- ---------------------------------------------------------------------
ALTER TABLE incidencia ALTER COLUMN solicitado_por DROP NOT NULL;
ALTER TABLE incidencia ADD COLUMN solicitado_por_empleado boolean NOT NULL DEFAULT false;
ALTER TABLE incidencia ADD COLUMN cancelado_por_empleado boolean NOT NULL DEFAULT false;

-- Las reglas de quién resolvió/canceló se reescriben para admitir al empleado.
DO $$
DECLARE r record;
BEGIN
    FOR r IN
        SELECT conname FROM pg_constraint
        WHERE conrelid = 'incidencia'::regclass AND contype = 'c'
          AND (pg_get_constraintdef(oid) LIKE '%= (resuelto_por IS NULL)%'
               OR (pg_get_constraintdef(oid) LIKE '%cancelado_por IS NOT NULL%'
                   AND pg_get_constraintdef(oid) NOT LIKE '%motivo_cancelacion%'))
    LOOP
        EXECUTE format('ALTER TABLE incidencia DROP CONSTRAINT %I', r.conname);
    END LOOP;
END
$$;

ALTER TABLE incidencia
    ADD CONSTRAINT ck_incidencia_solicitante CHECK (solicitado_por IS NOT NULL OR solicitado_por_empleado),
    ADD CONSTRAINT ck_incidencia_solicitada_sin_resolver CHECK (estado <> 'SOLICITADA' OR resuelto_por IS NULL),
    ADD CONSTRAINT ck_incidencia_resuelta_con_quien CHECK (estado NOT IN ('APROBADA', 'RECHAZADA') OR resuelto_por IS NOT NULL),
    ADD CONSTRAINT ck_incidencia_cancelada_con_quien CHECK (
        (estado = 'CANCELADA') = (cancelado_por IS NOT NULL OR cancelado_por_empleado));

-- ---------------------------------------------------------------------
-- Aclaraciones: el empleado avisa que algo de un día no cuadra y RH responde.
-- Solo se agregan; la respuesta se escribe una vez.
-- ---------------------------------------------------------------------
CREATE TABLE aclaracion (
    aclaracion_id   bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id      bigint      NOT NULL REFERENCES empresa (empresa_id),
    empleado_id     bigint      NOT NULL,
    fecha           date        NOT NULL,
    mensaje         text        NOT NULL CHECK (length(trim(mensaje)) BETWEEN 5 AND 600),
    estado          text        NOT NULL DEFAULT 'PENDIENTE' CHECK (estado IN ('PENDIENTE', 'RESPONDIDA')),
    respuesta       text,
    respondido_por  bigint,
    respondido_en   timestamptz,
    creado_en       timestamptz NOT NULL DEFAULT now(),
    UNIQUE (empresa_id, aclaracion_id),
    FOREIGN KEY (empresa_id, empleado_id)    REFERENCES empleado (empresa_id, empleado_id),
    FOREIGN KEY (empresa_id, respondido_por) REFERENCES usuario (empresa_id, usuario_id),
    CHECK ((estado = 'RESPONDIDA') = (respondido_por IS NOT NULL AND length(trim(coalesce(respuesta, ''))) >= 2))
);

CREATE INDEX ix_aclaracion_pendientes ON aclaracion (empresa_id, estado, creado_en);
CREATE INDEX ix_aclaracion_empleado ON aclaracion (empresa_id, empleado_id, creado_en DESC);

CREATE OR REPLACE FUNCTION fn_aclaracion_respondida_inalterable() RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    IF OLD.estado = 'RESPONDIDA' THEN
        RAISE EXCEPTION 'La aclaración % ya fue respondida', OLD.aclaracion_id USING ERRCODE = 'P0001';
    END IF;
    IF NEW.empleado_id <> OLD.empleado_id OR NEW.fecha <> OLD.fecha OR NEW.mensaje <> OLD.mensaje THEN
        RAISE EXCEPTION 'La aclaración no se puede modificar' USING ERRCODE = 'P0001';
    END IF;
    RETURN NEW;
END
$$;

CREATE TRIGGER tg_aclaracion_inalterable BEFORE UPDATE ON aclaracion
    FOR EACH ROW EXECUTE FUNCTION fn_aclaracion_respondida_inalterable();

ALTER TABLE aclaracion ENABLE ROW LEVEL SECURITY;
CREATE POLICY pol_aclaracion ON aclaracion
    USING (empresa_id = app_empresa_id()) WITH CHECK (empresa_id = app_empresa_id());
GRANT SELECT, INSERT, UPDATE ON aclaracion TO ${app_role};
