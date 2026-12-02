-- =====================================================================
-- Checador · V10 contadores (una cuenta que entra a varias empresas cliente)
--   · contador: la cuenta (sin empresa, sin RLS). Entra por /api/contador.
--   · contador_empresa: a qué empresas le dio acceso la consola.
--   · Por cada empresa asignada hay un usuario "sombra" con rol CONTADOR en esa empresa
--     (usuario.contador_id). Al entrar a una empresa, el contador recibe una sesión normal
--     del panel con ese usuario: RLS, bitácora y correcciones funcionan igual que siempre,
--     y en la bitácora queda su nombre (usuario.nombre_mostrado).
--     El usuario sombra no puede entrar por el login del panel (su contraseña es inválida).
--   · checada_correccion.reemplaza_checada_id: una corrección de hora directa da de alta la
--     checada nueva y anula la original; esta columna liga ambas para poder revertirla.
-- =====================================================================

CREATE TABLE contador (
    contador_id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nombre                text        NOT NULL CHECK (length(trim(nombre)) >= 2),
    correo                text        NOT NULL,
    password_hash         text        NOT NULL,
    activo                boolean     NOT NULL DEFAULT true,
    debe_cambiar_password boolean     NOT NULL DEFAULT true,
    intentos_fallidos     smallint    NOT NULL DEFAULT 0,
    bloqueado_hasta       timestamptz,
    ultimo_acceso         timestamptz,
    creado_en             timestamptz NOT NULL DEFAULT now(),
    actualizado_en        timestamptz NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX uq_contador_correo ON contador (lower(correo));

CREATE TRIGGER tg_contador_actualizado BEFORE UPDATE ON contador
    FOR EACH ROW EXECUTE FUNCTION fn_tocar_actualizado_en();

CREATE TABLE contador_empresa (
    contador_id bigint      NOT NULL REFERENCES contador (contador_id),
    empresa_id  bigint      NOT NULL REFERENCES empresa (empresa_id),
    creado_en   timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (contador_id, empresa_id)
);

CREATE INDEX ix_contador_empresa_empresa ON contador_empresa (empresa_id);

-- Sin RLS a propósito: no son datos de una empresa. Solo los usan la consola y el login del contador.
GRANT SELECT, INSERT, UPDATE ON contador TO ${app_role};
GRANT SELECT, INSERT, DELETE ON contador_empresa TO ${app_role};

-- ---------------------------------------------------------------------
-- Usuario sombra con rol CONTADOR
-- ---------------------------------------------------------------------

ALTER TABLE usuario DROP CONSTRAINT IF EXISTS usuario_rol_check;
ALTER TABLE usuario ADD CONSTRAINT usuario_rol_check
    CHECK (rol IN ('ADMIN_RH', 'JEFE_AREA', 'EMPLEADO', 'CONTADOR'));

ALTER TABLE usuario ADD COLUMN contador_id bigint REFERENCES contador (contador_id);
ALTER TABLE usuario ADD COLUMN nombre_mostrado text;
ALTER TABLE usuario ADD CONSTRAINT ck_usuario_contador
    CHECK ((rol = 'CONTADOR') = (contador_id IS NOT NULL));

CREATE UNIQUE INDEX uq_usuario_contador_empresa ON usuario (empresa_id, contador_id) WHERE contador_id IS NOT NULL;

-- ---------------------------------------------------------------------
-- Corrección de hora directa (reemplazo de una checada)
-- ---------------------------------------------------------------------

ALTER TABLE checada_correccion ADD COLUMN reemplaza_checada_id bigint;
ALTER TABLE checada_correccion
    ADD FOREIGN KEY (empresa_id, reemplaza_checada_id) REFERENCES checada (empresa_id, checada_id);
ALTER TABLE checada_correccion
    ADD CONSTRAINT ck_correccion_reemplaza CHECK (reemplaza_checada_id IS NULL OR tipo = 'ALTA');

-- El trigger de inalterabilidad no conoce la columna nueva: se fija al crear la corrección y no cambia.
CREATE OR REPLACE FUNCTION fn_correccion_reemplazo_fijo() RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    IF NEW.reemplaza_checada_id IS DISTINCT FROM OLD.reemplaza_checada_id THEN
        RAISE EXCEPTION 'La checada que reemplaza una corrección no cambia' USING ERRCODE = 'insufficient_privilege';
    END IF;
    RETURN NEW;
END
$$;

CREATE TRIGGER tg_correccion_reemplazo_fijo BEFORE UPDATE ON checada_correccion
    FOR EACH ROW EXECUTE FUNCTION fn_correccion_reemplazo_fijo();

-- ---------------------------------------------------------------------
-- Contador: sus empresas con los números del día (cruza empresas).
-- ---------------------------------------------------------------------

CREATE OR REPLACE FUNCTION contador_empresas(p_contador_id bigint)
    RETURNS TABLE (
        empresa_id     bigint,
        clave          text,
        nombre         text,
        activo         boolean,
        empleados      bigint,
        sucursales     bigint,
        checadas_hoy   bigint,
        por_revisar    bigint,
        rechazadas     bigint,
        ultima_checada timestamptz
    )
    LANGUAGE sql STABLE SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
    SELECT e.empresa_id, e.clave, coalesce(e.nombre_comercial, e.razon_social), e.activo,
           (SELECT count(*) FROM empleado x WHERE x.empresa_id = e.empresa_id AND x.activo),
           (SELECT count(*) FROM sucursal x WHERE x.empresa_id = e.empresa_id AND x.activo),
           (SELECT count(*) FROM checada c
             WHERE c.empresa_id = e.empresa_id
               AND c.ts_checada >= (date_trunc('day', now() AT TIME ZONE e.zona_horaria) AT TIME ZONE e.zona_horaria)),
           (SELECT count(*) FROM checada c
             WHERE c.empresa_id = e.empresa_id AND c.requiere_revision
               AND NOT EXISTS (SELECT 1 FROM checada_revision r WHERE r.checada_id = c.checada_id)),
           (SELECT count(*) FROM checada_rechazada r WHERE r.empresa_id = e.empresa_id AND r.atendida_en IS NULL),
           (SELECT max(c.ts_checada) FROM checada c WHERE c.empresa_id = e.empresa_id)
    FROM contador_empresa ce
    JOIN empresa e ON e.empresa_id = ce.empresa_id
    JOIN contador k ON k.contador_id = ce.contador_id AND k.activo
    WHERE ce.contador_id = p_contador_id
    ORDER BY lower(coalesce(e.nombre_comercial, e.razon_social))
$$;

-- Nombres de todas las empresas para la consola al asignar (no trae datos de nadie).
CREATE OR REPLACE FUNCTION consola_empresas_nombres()
    RETURNS TABLE (empresa_id bigint, nombre text, activo boolean)
    LANGUAGE sql STABLE SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
    SELECT e.empresa_id, coalesce(e.nombre_comercial, e.razon_social), e.activo
    FROM empresa e
    ORDER BY lower(coalesce(e.nombre_comercial, e.razon_social))
$$;

REVOKE ALL ON FUNCTION contador_empresas(bigint) FROM PUBLIC;
REVOKE ALL ON FUNCTION consola_empresas_nombres() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION contador_empresas(bigint) TO ${app_role};
GRANT EXECUTE ON FUNCTION consola_empresas_nombres() TO ${app_role};
