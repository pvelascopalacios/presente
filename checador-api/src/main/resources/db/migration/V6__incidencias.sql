-- =====================================================================
-- Fase 5: incidencias (vacaciones, permisos, incapacidades…) y saldo de vacaciones.
-- =====================================================================

-- ---------------------------------------------------------------------
-- Catálogo de tipos de incidencia, por empresa (RH lo puede ajustar).
-- ---------------------------------------------------------------------

CREATE TABLE tipo_incidencia (
    tipo_incidencia_id   bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id           bigint      NOT NULL REFERENCES empresa (empresa_id),
    clave                text        NOT NULL CHECK (clave ~ '^[A-Z][A-Z0-9_]{1,29}$'),
    nombre               text        NOT NULL CHECK (length(trim(nombre)) >= 3),
    con_goce             boolean     NOT NULL,           -- el día se paga
    descuenta_vacaciones boolean     NOT NULL DEFAULT false,
    requiere_folio       boolean     NOT NULL DEFAULT false, -- p. ej. folio de incapacidad del IMSS
    activo               boolean     NOT NULL DEFAULT true,
    creado_en            timestamptz NOT NULL DEFAULT now(),
    actualizado_en       timestamptz NOT NULL DEFAULT now(),
    UNIQUE (empresa_id, tipo_incidencia_id),
    CONSTRAINT uq_tipo_incidencia_clave UNIQUE (empresa_id, clave),
    CONSTRAINT uq_tipo_incidencia_nombre UNIQUE (empresa_id, nombre)
);

CREATE TRIGGER tg_tipo_incidencia_actualizado BEFORE UPDATE ON tipo_incidencia
    FOR EACH ROW EXECUTE FUNCTION fn_tocar_actualizado_en();

-- Tipos de inicio para una empresa.
CREATE OR REPLACE FUNCTION fn_tipos_incidencia_iniciales(p_empresa bigint) RETURNS void
    LANGUAGE sql
AS $$
    INSERT INTO tipo_incidencia (empresa_id, clave, nombre, con_goce, descuenta_vacaciones, requiere_folio)
    VALUES (p_empresa, 'VACACIONES',       'Vacaciones',               true,  true,  false),
           (p_empresa, 'PERMISO_CON_GOCE', 'Permiso con goce de sueldo', true,  false, false),
           (p_empresa, 'PERMISO_SIN_GOCE', 'Permiso sin goce de sueldo', false, false, false),
           (p_empresa, 'INCAPACIDAD',      'Incapacidad del IMSS',     false, false, true),
           (p_empresa, 'FALTA_JUSTIFICADA','Falta justificada',        false, false, false),
           (p_empresa, 'DIA_ECONOMICO',    'Día económico',            true,  false, false)
    ON CONFLICT DO NOTHING
$$;

SELECT fn_tipos_incidencia_iniciales(empresa_id) FROM empresa;

-- Cada empresa nueva nace con su catálogo.
CREATE OR REPLACE FUNCTION fn_empresa_tipos_incidencia() RETURNS trigger
    LANGUAGE plpgsql SECURITY DEFINER
    SET search_path = public
AS $$
BEGIN
    PERFORM fn_tipos_incidencia_iniciales(NEW.empresa_id);
    RETURN NEW;
END
$$;

CREATE TRIGGER tg_empresa_tipos_incidencia AFTER INSERT ON empresa
    FOR EACH ROW EXECUTE FUNCTION fn_empresa_tipos_incidencia();

-- ---------------------------------------------------------------------
-- Incidencias. RH las captura ya aprobadas; un jefe de área las solicita
-- y RH las aprueba o rechaza. Una aprobada se puede cancelar (con motivo),
-- nunca borrar. No puede haber dos vigentes del mismo empleado en días que se cruzan.
-- ---------------------------------------------------------------------

CREATE TABLE incidencia (
    incidencia_id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id            bigint      NOT NULL REFERENCES empresa (empresa_id),
    empleado_id           bigint      NOT NULL,
    tipo_incidencia_id    bigint      NOT NULL,
    fecha_inicio          date        NOT NULL,
    fecha_fin             date        NOT NULL,
    periodo               daterange   GENERATED ALWAYS AS (daterange(fecha_inicio, fecha_fin, '[]')) STORED,
    dias_laborables       smallint    NOT NULL CHECK (dias_laborables >= 0),
    folio                 text,
    motivo                text        NOT NULL CHECK (length(trim(motivo)) >= 5),
    estado                text        NOT NULL CHECK (estado IN ('SOLICITADA', 'APROBADA', 'RECHAZADA', 'CANCELADA')),
    solicitado_por        bigint      NOT NULL,
    resuelto_por          bigint,
    resuelto_en           timestamptz,
    comentario_resolucion text,
    cancelado_por         bigint,
    cancelado_en          timestamptz,
    motivo_cancelacion    text,
    creado_en             timestamptz NOT NULL DEFAULT now(),
    actualizado_en        timestamptz NOT NULL DEFAULT now(),
    UNIQUE (empresa_id, incidencia_id),
    FOREIGN KEY (empresa_id, empleado_id)        REFERENCES empleado (empresa_id, empleado_id),
    FOREIGN KEY (empresa_id, tipo_incidencia_id) REFERENCES tipo_incidencia (empresa_id, tipo_incidencia_id),
    FOREIGN KEY (empresa_id, solicitado_por)     REFERENCES usuario (empresa_id, usuario_id),
    FOREIGN KEY (empresa_id, resuelto_por)       REFERENCES usuario (empresa_id, usuario_id),
    FOREIGN KEY (empresa_id, cancelado_por)      REFERENCES usuario (empresa_id, usuario_id),
    CHECK (fecha_fin >= fecha_inicio),
    CHECK (fecha_fin - fecha_inicio < 366),
    CHECK ((estado = 'SOLICITADA') = (resuelto_por IS NULL)),
    CHECK ((estado = 'CANCELADA') = (cancelado_por IS NOT NULL)),
    CHECK (estado <> 'CANCELADA' OR length(trim(coalesce(motivo_cancelacion, ''))) >= 5),
    CONSTRAINT ex_incidencia_traslape EXCLUDE USING gist (empleado_id WITH =, periodo WITH &&)
        WHERE (estado IN ('SOLICITADA', 'APROBADA'))
);

CREATE INDEX ix_incidencia_periodo ON incidencia USING gist (empresa_id, periodo);
CREATE INDEX ix_incidencia_estado  ON incidencia (empresa_id, estado, fecha_inicio DESC);

CREATE TRIGGER tg_incidencia_actualizado BEFORE UPDATE ON incidencia
    FOR EACH ROW EXECUTE FUNCTION fn_tocar_actualizado_en();

-- Una incidencia rechazada o cancelada ya no cambia.
CREATE OR REPLACE FUNCTION fn_incidencia_cerrada_inalterable() RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    IF OLD.estado IN ('RECHAZADA', 'CANCELADA') THEN
        RAISE EXCEPTION 'La incidencia % ya está cerrada', OLD.incidencia_id USING ERRCODE = 'P0001';
    END IF;
    RETURN NEW;
END
$$;

CREATE TRIGGER tg_incidencia_cerrada BEFORE UPDATE ON incidencia
    FOR EACH ROW EXECUTE FUNCTION fn_incidencia_cerrada_inalterable();

-- ---------------------------------------------------------------------
-- Ajustes al saldo de vacaciones (saldo inicial al arrancar el sistema,
-- días tomados antes, correcciones). Solo se insertan.
-- ---------------------------------------------------------------------

CREATE TABLE vacaciones_ajuste (
    vacaciones_ajuste_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id           bigint      NOT NULL REFERENCES empresa (empresa_id),
    empleado_id          bigint      NOT NULL,
    dias                 smallint    NOT NULL CHECK (dias <> 0 AND dias BETWEEN -60 AND 60),
    motivo               text        NOT NULL CHECK (length(trim(motivo)) >= 5),
    creado_por           bigint      NOT NULL,
    creado_en            timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (empresa_id, empleado_id) REFERENCES empleado (empresa_id, empleado_id),
    FOREIGN KEY (empresa_id, creado_por)  REFERENCES usuario (empresa_id, usuario_id)
);

CREATE TRIGGER tg_vacaciones_ajuste_inalterable BEFORE UPDATE OR DELETE ON vacaciones_ajuste
    FOR EACH ROW EXECUTE FUNCTION fn_bloquear_cambios();

-- ---------------------------------------------------------------------
-- La jornada reconoce los días cubiertos por una incidencia aprobada.
-- ---------------------------------------------------------------------

ALTER TABLE jornada_dia DROP CONSTRAINT jornada_dia_estado_check;
ALTER TABLE jornada_dia ADD CONSTRAINT jornada_dia_estado_check CHECK (estado IN (
    'COMPLETA', 'EN_CURSO', 'SIN_SALIDA', 'PENDIENTE', 'FALTA', 'DESCANSO', 'FESTIVO',
    'DESCANSO_TRABAJADO', 'FESTIVO_TRABAJADO', 'SIN_TURNO', 'INCIDENCIA'));
ALTER TABLE jornada_dia ADD COLUMN incidencia_id bigint;
ALTER TABLE jornada_dia ADD FOREIGN KEY (empresa_id, incidencia_id) REFERENCES incidencia (empresa_id, incidencia_id);
ALTER TABLE jornada_dia ADD CHECK (estado <> 'INCIDENCIA' OR incidencia_id IS NOT NULL);

-- ---------------------------------------------------------------------
-- RLS y permisos
-- ---------------------------------------------------------------------

DO $$
DECLARE
    t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['tipo_incidencia', 'incidencia', 'vacaciones_ajuste']
    LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
        EXECUTE format('CREATE POLICY %I ON %I USING (empresa_id = app_empresa_id()) WITH CHECK (empresa_id = app_empresa_id())',
                       'pol_' || t, t);
    END LOOP;
END
$$;

GRANT SELECT, INSERT, UPDATE ON tipo_incidencia, incidencia TO ${app_role};
GRANT SELECT, INSERT         ON vacaciones_ajuste TO ${app_role};
GRANT USAGE ON ALL SEQUENCES IN SCHEMA public TO ${app_role};
