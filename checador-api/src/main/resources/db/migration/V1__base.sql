-- =====================================================================
-- Checador · V1 base
-- Organización, empleados, horarios, usuarios, bitácora y parámetros LFT.
-- Corre con el rol dueño (checador_owner). La app usa ${app_role}.
--
-- Reglas de este esquema:
--  * Todas las tablas de una empresa llevan empresa_id y Row-Level Security.
--    La app fija la empresa por transacción con set_config('app.empresa_id', ..., true).
--    Sin empresa fijada, la app no ve ninguna fila.
--  * Llaves foráneas compuestas (empresa_id, x_id): un registro nunca puede
--    apuntar a datos de otra empresa.
--  * bitacora solo admite INSERT (permisos + trigger).
-- =====================================================================

CREATE EXTENSION IF NOT EXISTS btree_gist;

-- ---------------------------------------------------------------------
-- Funciones de apoyo
-- ---------------------------------------------------------------------

-- Empresa activa de la transacción (NULL si no se fijó).
CREATE OR REPLACE FUNCTION app_empresa_id() RETURNS bigint
    LANGUAGE sql STABLE
AS $$
    SELECT NULLIF(current_setting('app.empresa_id', true), '')::bigint
$$;

-- Mantiene actualizado_en al día.
CREATE OR REPLACE FUNCTION fn_tocar_actualizado_en() RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    NEW.actualizado_en := now();
    RETURN NEW;
END
$$;

-- Bloquea UPDATE y DELETE en tablas de registro inalterable.
CREATE OR REPLACE FUNCTION fn_bloquear_cambios() RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'La tabla % es de registro inalterable: % no está permitido', TG_TABLE_NAME, TG_OP
        USING ERRCODE = 'insufficient_privilege';
END
$$;

-- ---------------------------------------------------------------------
-- Organización
-- ---------------------------------------------------------------------

CREATE TABLE empresa (
    empresa_id           bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    clave                text        NOT NULL UNIQUE CHECK (clave ~ '^[a-z0-9][a-z0-9-]{1,39}$'),
    razon_social         text        NOT NULL,
    nombre_comercial     text,
    rfc                  text        CHECK (rfc IS NULL OR rfc ~ '^[A-ZÑ&]{3,4}[0-9]{6}[A-Z0-9]{3}$'),
    zona_horaria         text        NOT NULL DEFAULT 'America/Mexico_City',
    aviso_privacidad_url text,
    activo               boolean     NOT NULL DEFAULT true,
    creado_en            timestamptz NOT NULL DEFAULT now(),
    actualizado_en       timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE sucursal (
    sucursal_id    bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id     bigint      NOT NULL REFERENCES empresa (empresa_id),
    nombre         text        NOT NULL,
    direccion      text,
    zona_horaria   text,       -- NULL = la de la empresa
    activo         boolean     NOT NULL DEFAULT true,
    creado_en      timestamptz NOT NULL DEFAULT now(),
    actualizado_en timestamptz NOT NULL DEFAULT now(),
    UNIQUE (empresa_id, sucursal_id),
    UNIQUE (empresa_id, nombre)
);

CREATE TABLE puesto (
    puesto_id      bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id     bigint      NOT NULL REFERENCES empresa (empresa_id),
    nombre         text        NOT NULL,
    activo         boolean     NOT NULL DEFAULT true,
    creado_en      timestamptz NOT NULL DEFAULT now(),
    actualizado_en timestamptz NOT NULL DEFAULT now(),
    UNIQUE (empresa_id, puesto_id),
    UNIQUE (empresa_id, nombre)
);

CREATE TABLE area (
    area_id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id       bigint      NOT NULL REFERENCES empresa (empresa_id),
    nombre           text        NOT NULL,
    jefe_empleado_id bigint,     -- FK se agrega después de crear empleado
    activo           boolean     NOT NULL DEFAULT true,
    creado_en        timestamptz NOT NULL DEFAULT now(),
    actualizado_en   timestamptz NOT NULL DEFAULT now(),
    UNIQUE (empresa_id, area_id),
    UNIQUE (empresa_id, nombre)
);

-- ---------------------------------------------------------------------
-- Empleados
-- ---------------------------------------------------------------------

CREATE TABLE empleado (
    empleado_id      bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id       bigint      NOT NULL REFERENCES empresa (empresa_id),
    numero_empleado  text        NOT NULL CHECK (numero_empleado ~ '^[0-9]{1,8}$'),
    nombre           text        NOT NULL,
    apellido_paterno text        NOT NULL,
    apellido_materno text,
    correo           text,
    telefono         text,
    fecha_ingreso    date        NOT NULL,
    fecha_baja       date,
    sucursal_id      bigint      NOT NULL,
    area_id          bigint,
    puesto_id        bigint,
    jefe_id          bigint,
    pin_hash         text,       -- BCrypt del PIN de 4 a 6 dígitos
    metodo_checada   text        NOT NULL DEFAULT 'FACIAL' CHECK (metodo_checada IN ('FACIAL', 'PIN')),
    activo           boolean     NOT NULL DEFAULT true,
    creado_en        timestamptz NOT NULL DEFAULT now(),
    actualizado_en   timestamptz NOT NULL DEFAULT now(),
    UNIQUE (empresa_id, empleado_id),
    UNIQUE (empresa_id, numero_empleado),
    CHECK (fecha_baja IS NULL OR fecha_baja >= fecha_ingreso),
    CHECK (jefe_id IS NULL OR jefe_id <> empleado_id),
    FOREIGN KEY (empresa_id, sucursal_id) REFERENCES sucursal (empresa_id, sucursal_id),
    FOREIGN KEY (empresa_id, area_id)     REFERENCES area (empresa_id, area_id),
    FOREIGN KEY (empresa_id, puesto_id)   REFERENCES puesto (empresa_id, puesto_id),
    FOREIGN KEY (empresa_id, jefe_id)     REFERENCES empleado (empresa_id, empleado_id)
);

ALTER TABLE area
    ADD FOREIGN KEY (empresa_id, jefe_empleado_id) REFERENCES empleado (empresa_id, empleado_id);

CREATE INDEX ix_empleado_sucursal ON empleado (empresa_id, sucursal_id) WHERE activo;
CREATE INDEX ix_empleado_area     ON empleado (empresa_id, area_id) WHERE activo;

-- ---------------------------------------------------------------------
-- Horarios
-- ---------------------------------------------------------------------

CREATE TABLE turno (
    turno_id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id       bigint      NOT NULL REFERENCES empresa (empresa_id),
    nombre           text        NOT NULL,
    hora_entrada     time        NOT NULL,
    hora_salida      time        NOT NULL,
    cruza_medianoche boolean     GENERATED ALWAYS AS (hora_salida <= hora_entrada) STORED,
    tolerancia_min   smallint    NOT NULL DEFAULT 10 CHECK (tolerancia_min BETWEEN 0 AND 120),
    comida_min       smallint    NOT NULL DEFAULT 60 CHECK (comida_min BETWEEN 0 AND 240),
    activo           boolean     NOT NULL DEFAULT true,
    creado_en        timestamptz NOT NULL DEFAULT now(),
    actualizado_en   timestamptz NOT NULL DEFAULT now(),
    UNIQUE (empresa_id, turno_id),
    UNIQUE (empresa_id, nombre),
    CHECK (hora_salida <> hora_entrada)
);

-- Días en que aplica el turno. dia_semana ISO: 1 = lunes … 7 = domingo.
CREATE TABLE turno_dia (
    turno_dia_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id   bigint   NOT NULL,
    turno_id     bigint   NOT NULL,
    dia_semana   smallint NOT NULL CHECK (dia_semana BETWEEN 1 AND 7),
    es_descanso  boolean  NOT NULL DEFAULT false,
    UNIQUE (turno_id, dia_semana),
    FOREIGN KEY (empresa_id, turno_id) REFERENCES turno (empresa_id, turno_id) ON DELETE CASCADE
);

-- Turno asignado con vigencia. La restricción EXCLUDE impide dos turnos traslapados
-- para la misma persona. vigente_hasta NULL = vigente sin fin.
CREATE TABLE empleado_turno (
    empleado_turno_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id        bigint      NOT NULL,
    empleado_id       bigint      NOT NULL,
    turno_id          bigint      NOT NULL,
    vigente_desde     date        NOT NULL,
    vigente_hasta     date,
    vigencia          daterange   GENERATED ALWAYS AS (daterange(vigente_desde, vigente_hasta, '[]')) STORED,
    creado_por        bigint,
    creado_en         timestamptz NOT NULL DEFAULT now(),
    CHECK (vigente_hasta IS NULL OR vigente_hasta >= vigente_desde),
    FOREIGN KEY (empresa_id, empleado_id) REFERENCES empleado (empresa_id, empleado_id),
    FOREIGN KEY (empresa_id, turno_id)    REFERENCES turno (empresa_id, turno_id),
    CONSTRAINT ex_empleado_turno_traslape EXCLUDE USING gist (empleado_id WITH =, vigencia WITH &&)
);

CREATE TABLE dia_festivo (
    dia_festivo_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id     bigint NOT NULL REFERENCES empresa (empresa_id),
    fecha          date   NOT NULL,
    descripcion    text   NOT NULL,
    sucursal_id    bigint, -- NULL = aplica a todas las sucursales
    FOREIGN KEY (empresa_id, sucursal_id) REFERENCES sucursal (empresa_id, sucursal_id),
    CONSTRAINT uq_dia_festivo UNIQUE NULLS NOT DISTINCT (empresa_id, fecha, sucursal_id)
);

-- ---------------------------------------------------------------------
-- Usuarios y bitácora
-- ---------------------------------------------------------------------

CREATE TABLE usuario (
    usuario_id        bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id        bigint      NOT NULL REFERENCES empresa (empresa_id),
    empleado_id       bigint,
    correo            text        NOT NULL,
    password_hash     text        NOT NULL,
    rol               text        NOT NULL CHECK (rol IN ('ADMIN_RH', 'JEFE_AREA', 'EMPLEADO')),
    activo            boolean     NOT NULL DEFAULT true,
    intentos_fallidos smallint    NOT NULL DEFAULT 0,
    bloqueado_hasta   timestamptz,
    ultimo_acceso     timestamptz,
    creado_en         timestamptz NOT NULL DEFAULT now(),
    actualizado_en    timestamptz NOT NULL DEFAULT now(),
    UNIQUE (empresa_id, usuario_id),
    UNIQUE (empleado_id),
    FOREIGN KEY (empresa_id, empleado_id) REFERENCES empleado (empresa_id, empleado_id)
);

-- El correo identifica al usuario en todo el sistema (el login aún no conoce la empresa).
CREATE UNIQUE INDEX uq_usuario_correo ON usuario (lower(correo));

ALTER TABLE empleado_turno
    ADD FOREIGN KEY (empresa_id, creado_por) REFERENCES usuario (empresa_id, usuario_id);

-- Auditoría de toda acción relevante. Solo INSERT.
CREATE TABLE bitacora (
    bitacora_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id  bigint      NOT NULL REFERENCES empresa (empresa_id),
    usuario_id  bigint,
    accion      text        NOT NULL,
    entidad     text        NOT NULL,
    entidad_id  text,
    antes       jsonb,
    despues     jsonb,
    ip          inet,
    user_agent  text,
    creado_en   timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (empresa_id, usuario_id) REFERENCES usuario (empresa_id, usuario_id)
);

CREATE INDEX ix_bitacora_entidad ON bitacora (empresa_id, entidad, entidad_id, creado_en DESC);

CREATE TRIGGER tg_bitacora_inalterable
    BEFORE UPDATE OR DELETE ON bitacora
    FOR EACH ROW EXECUTE FUNCTION fn_bloquear_cambios();

-- ---------------------------------------------------------------------
-- Parámetros de la LFT (globales, no por empresa)
-- Fuente: DOF 1 de mayo de 2026, reforma a la LFT en materia de reducción
-- de jornada (arts. 59, 66, 68 y transitorios segundo y cuarto).
-- Validar con el abogado del cliente desde cuándo aplica cada límite.
-- ---------------------------------------------------------------------

CREATE TABLE lft_parametro (
    lft_parametro_id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    vigente_desde             date         NOT NULL UNIQUE,
    jornada_max_semanal       numeric(4,1) NOT NULL CHECK (jornada_max_semanal > 0),
    extra_max_semanal         numeric(4,1) NOT NULL CHECK (extra_max_semanal >= 0),
    extra_max_horas_dia       numeric(3,1) NOT NULL CHECK (extra_max_horas_dia >= 0),
    extra_max_dias_semana     smallint     NOT NULL CHECK (extra_max_dias_semana BETWEEN 0 AND 7),
    excedente_max_semanal     numeric(3,1) NOT NULL CHECK (excedente_max_semanal >= 0),
    jornada_total_max_dia     numeric(4,1) NOT NULL CHECK (jornada_total_max_dia > 0),
    dias_trabajo_por_descanso smallint     NOT NULL DEFAULT 6,
    fuente                    text         NOT NULL
);

INSERT INTO lft_parametro (vigente_desde, jornada_max_semanal, extra_max_semanal, extra_max_horas_dia,
                           extra_max_dias_semana, excedente_max_semanal, jornada_total_max_dia, fuente)
VALUES ('2026-05-01', 48, 9, 4, 4, 4, 12, 'DOF 01/05/2026, transitorios 2o y 4o (2026); arts. 66 y 68 reformados'),
       ('2027-01-01', 46, 9, 4, 4, 4, 12, 'DOF 01/05/2026, transitorios 2o y 4o (2027)'),
       ('2028-01-01', 44, 10, 4, 4, 4, 12, 'DOF 01/05/2026, transitorios 2o y 4o (2028)'),
       ('2029-01-01', 42, 11, 4, 4, 4, 12, 'DOF 01/05/2026, transitorios 2o y 4o (2029)'),
       ('2030-01-01', 40, 12, 4, 4, 4, 12, 'DOF 01/05/2026, transitorios 2o y 4o (2030); art. 59');

-- ---------------------------------------------------------------------
-- actualizado_en automático
-- ---------------------------------------------------------------------

CREATE TRIGGER tg_empresa_actualizado  BEFORE UPDATE ON empresa  FOR EACH ROW EXECUTE FUNCTION fn_tocar_actualizado_en();
CREATE TRIGGER tg_sucursal_actualizado BEFORE UPDATE ON sucursal FOR EACH ROW EXECUTE FUNCTION fn_tocar_actualizado_en();
CREATE TRIGGER tg_puesto_actualizado   BEFORE UPDATE ON puesto   FOR EACH ROW EXECUTE FUNCTION fn_tocar_actualizado_en();
CREATE TRIGGER tg_area_actualizado     BEFORE UPDATE ON area     FOR EACH ROW EXECUTE FUNCTION fn_tocar_actualizado_en();
CREATE TRIGGER tg_empleado_actualizado BEFORE UPDATE ON empleado FOR EACH ROW EXECUTE FUNCTION fn_tocar_actualizado_en();
CREATE TRIGGER tg_turno_actualizado    BEFORE UPDATE ON turno    FOR EACH ROW EXECUTE FUNCTION fn_tocar_actualizado_en();
CREATE TRIGGER tg_usuario_actualizado  BEFORE UPDATE ON usuario  FOR EACH ROW EXECUTE FUNCTION fn_tocar_actualizado_en();

-- ---------------------------------------------------------------------
-- Row-Level Security por empresa
-- (ENABLE, no FORCE: el dueño migra y las funciones SECURITY DEFINER
--  pueden leer sin empresa fijada; la app nunca es dueña.)
-- ---------------------------------------------------------------------

ALTER TABLE empresa ENABLE ROW LEVEL SECURITY;
CREATE POLICY pol_empresa ON empresa
    USING (empresa_id = app_empresa_id())
    WITH CHECK (empresa_id = app_empresa_id());

DO $$
DECLARE
    t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['sucursal', 'puesto', 'area', 'empleado', 'turno', 'turno_dia',
                             'empleado_turno', 'dia_festivo', 'usuario', 'bitacora']
    LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
        EXECUTE format('CREATE POLICY %I ON %I USING (empresa_id = app_empresa_id()) WITH CHECK (empresa_id = app_empresa_id())',
                       'pol_' || t, t);
    END LOOP;
END
$$;

-- ---------------------------------------------------------------------
-- Login: busca al usuario por correo antes de conocer su empresa.
-- SECURITY DEFINER = corre como dueño y no le aplica RLS.
-- ---------------------------------------------------------------------

CREATE OR REPLACE FUNCTION auth_usuario_por_correo(p_correo text)
    RETURNS TABLE (usuario_id bigint, empresa_id bigint, empleado_id bigint, password_hash text,
                   rol text, activo boolean, bloqueado_hasta timestamptz)
    LANGUAGE sql STABLE SECURITY DEFINER
    SET search_path = public, pg_temp
AS $$
    SELECT u.usuario_id, u.empresa_id, u.empleado_id, u.password_hash, u.rol,
           (u.activo AND e.activo), u.bloqueado_hasta
    FROM usuario u
    JOIN empresa e ON e.empresa_id = u.empresa_id
    WHERE lower(u.correo) = lower(p_correo)
$$;

REVOKE ALL ON FUNCTION auth_usuario_por_correo(text) FROM PUBLIC;

-- ---------------------------------------------------------------------
-- Permisos del rol de la aplicación
-- Sin DELETE en empresa, empleado, usuario ni empleado_turno: se dan de baja, no se borran.
-- ---------------------------------------------------------------------

GRANT USAGE ON SCHEMA public TO ${app_role};

GRANT SELECT, INSERT, UPDATE         ON empresa, sucursal, puesto, area, empleado, turno, usuario TO ${app_role};
GRANT SELECT, INSERT, UPDATE         ON empleado_turno TO ${app_role};
GRANT SELECT, INSERT, UPDATE, DELETE ON turno_dia, dia_festivo TO ${app_role};
GRANT SELECT, INSERT                 ON bitacora TO ${app_role};
GRANT SELECT                         ON lft_parametro TO ${app_role};

GRANT USAGE ON ALL SEQUENCES IN SCHEMA public TO ${app_role};

GRANT EXECUTE ON FUNCTION app_empresa_id() TO ${app_role};
GRANT EXECUTE ON FUNCTION auth_usuario_por_correo(text) TO ${app_role};
