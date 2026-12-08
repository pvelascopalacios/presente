-- =====================================================================
-- Roles rotativos: un ciclo que se repite (por días o por semanas) con
-- grupos desfasados. El empleado se asigna a un grupo en lugar de un
-- turno fijo; cada día le toca el turno que marque el ciclo.
-- También se permiten turnos de 24 horas (entrada = salida).
-- =====================================================================

-- Turno de 24 h: la entrada y la salida pueden ser la misma hora (sale al día siguiente).
DO $$
DECLARE c text;
BEGIN
    FOR c IN SELECT conname FROM pg_constraint
             WHERE conrelid = 'turno'::regclass AND contype = 'c'
               AND pg_get_constraintdef(oid) ILIKE '%hora_salida <> hora_entrada%'
    LOOP
        EXECUTE format('ALTER TABLE turno DROP CONSTRAINT %I', c);
    END LOOP;
END $$;

-- ---------------------------------------------------------------------
-- tipo DIAS: cada paso es un día (24×48 = [Turno 24 h, descanso, descanso]).
-- tipo SEMANAS: cada paso es una semana de lunes a domingo; los descansos
-- de la semana son los del turno de ese paso.
-- ---------------------------------------------------------------------
CREATE TABLE rol_rotativo (
    rol_rotativo_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id      bigint      NOT NULL REFERENCES empresa (empresa_id),
    nombre          text        NOT NULL CHECK (length(trim(nombre)) BETWEEN 2 AND 80),
    tipo            text        NOT NULL CHECK (tipo IN ('DIAS', 'SEMANAS')),
    activo          boolean     NOT NULL DEFAULT true,
    creado_en       timestamptz NOT NULL DEFAULT now(),
    actualizado_en  timestamptz NOT NULL DEFAULT now(),
    UNIQUE (empresa_id, rol_rotativo_id)
);
CREATE UNIQUE INDEX ux_rol_rotativo_nombre ON rol_rotativo (empresa_id, lower(trim(nombre)));

CREATE TRIGGER tg_rol_rotativo_actualizado BEFORE UPDATE ON rol_rotativo
    FOR EACH ROW EXECUTE FUNCTION fn_tocar_actualizado_en();

-- Pasos del ciclo, en orden. turno_id NULL = descanso (todo el día o toda la semana).
CREATE TABLE rol_paso (
    empresa_id      bigint   NOT NULL,
    rol_rotativo_id bigint   NOT NULL,
    posicion        smallint NOT NULL CHECK (posicion BETWEEN 0 AND 59),
    turno_id        bigint,
    PRIMARY KEY (rol_rotativo_id, posicion),
    FOREIGN KEY (empresa_id, rol_rotativo_id) REFERENCES rol_rotativo (empresa_id, rol_rotativo_id) ON DELETE CASCADE,
    FOREIGN KEY (empresa_id, turno_id)        REFERENCES turno (empresa_id, turno_id)
);

-- Grupos: fecha_inicio es el día (o el lunes) en que el grupo está en el primer paso del ciclo.
CREATE TABLE rol_grupo (
    rol_grupo_id    bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id      bigint      NOT NULL,
    rol_rotativo_id bigint      NOT NULL,
    nombre          text        NOT NULL CHECK (length(trim(nombre)) BETWEEN 1 AND 30),
    fecha_inicio    date        NOT NULL,
    activo          boolean     NOT NULL DEFAULT true,
    creado_en       timestamptz NOT NULL DEFAULT now(),
    UNIQUE (empresa_id, rol_grupo_id),
    FOREIGN KEY (empresa_id, rol_rotativo_id) REFERENCES rol_rotativo (empresa_id, rol_rotativo_id)
);
CREATE UNIQUE INDEX ux_rol_grupo_nombre ON rol_grupo (rol_rotativo_id, lower(trim(nombre)));

ALTER TABLE rol_rotativo ENABLE ROW LEVEL SECURITY;
CREATE POLICY pol_rol_rotativo ON rol_rotativo
    USING (empresa_id = app_empresa_id()) WITH CHECK (empresa_id = app_empresa_id());
ALTER TABLE rol_paso ENABLE ROW LEVEL SECURITY;
CREATE POLICY pol_rol_paso ON rol_paso
    USING (empresa_id = app_empresa_id()) WITH CHECK (empresa_id = app_empresa_id());
ALTER TABLE rol_grupo ENABLE ROW LEVEL SECURITY;
CREATE POLICY pol_rol_grupo ON rol_grupo
    USING (empresa_id = app_empresa_id()) WITH CHECK (empresa_id = app_empresa_id());

GRANT SELECT, INSERT, UPDATE ON rol_rotativo TO ${app_role};
GRANT SELECT, INSERT, UPDATE, DELETE ON rol_paso TO ${app_role};
GRANT SELECT, INSERT, UPDATE ON rol_grupo TO ${app_role};

-- ---------------------------------------------------------------------
-- La asignación del empleado es a un turno fijo o a un grupo de un rol (una de las dos).
-- Sigue sin traslapes (ex_empleado_turno_traslape) y con su historial.
-- ---------------------------------------------------------------------
ALTER TABLE empleado_turno ALTER COLUMN turno_id DROP NOT NULL;
ALTER TABLE empleado_turno ADD COLUMN rol_grupo_id bigint;
ALTER TABLE empleado_turno
    ADD CONSTRAINT fk_empleado_turno_rol_grupo FOREIGN KEY (empresa_id, rol_grupo_id) REFERENCES rol_grupo (empresa_id, rol_grupo_id),
    ADD CONSTRAINT ck_empleado_turno_uno CHECK ((turno_id IS NULL) <> (rol_grupo_id IS NULL));
CREATE INDEX ix_empleado_turno_rol_grupo ON empleado_turno (rol_grupo_id) WHERE rol_grupo_id IS NOT NULL;
