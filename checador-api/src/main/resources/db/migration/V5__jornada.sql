-- =====================================================================
-- Fase 4: motor de jornada y alertas de la LFT.
--
-- jornada_dia es un cálculo derivado de las checadas (que siguen siendo la
-- prueba inalterable): se puede recalcular cuantas veces haga falta.
-- alerta guarda los avisos para RH; su historia (quién la atendió y cuándo)
-- queda además en la bitácora.
-- =====================================================================

-- ---------------------------------------------------------------------
-- Jornada por empleado y día. La fecha es la del día en que empezó la
-- jornada (la de la entrada), aunque la salida caiga al día siguiente.
-- ---------------------------------------------------------------------

CREATE TABLE jornada_dia (
    jornada_dia_id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id                 bigint      NOT NULL REFERENCES empresa (empresa_id),
    empleado_id                bigint      NOT NULL,
    fecha                      date        NOT NULL,
    sucursal_id                bigint      NOT NULL,
    turno_id                   bigint,
    estado                     text        NOT NULL CHECK (estado IN (
                                   'COMPLETA',            -- entrada y salida
                                   'EN_CURSO',            -- entró y aún no sale (día abierto)
                                   'SIN_SALIDA',          -- entró y el día cerró sin salida
                                   'PENDIENTE',           -- día laborable de hoy sin entrada todavía
                                   'FALTA',               -- día laborable cerrado sin checadas
                                   'DESCANSO',
                                   'FESTIVO',
                                   'DESCANSO_TRABAJADO',
                                   'FESTIVO_TRABAJADO',
                                   'SIN_TURNO')),         -- checó sin turno asignado
    entrada                    timestamptz,
    salida                     timestamptz,
    checadas                   smallint    NOT NULL DEFAULT 0 CHECK (checadas >= 0),
    minutos_trabajados         integer     NOT NULL DEFAULT 0 CHECK (minutos_trabajados >= 0),
    minutos_comida             integer     NOT NULL DEFAULT 0 CHECK (minutos_comida >= 0),
    minutos_ordinarios         integer     NOT NULL DEFAULT 0 CHECK (minutos_ordinarios >= 0),
    minutos_extra              integer     NOT NULL DEFAULT 0 CHECK (minutos_extra >= 0),
    minutos_descanso_trabajado integer     NOT NULL DEFAULT 0 CHECK (minutos_descanso_trabajado >= 0),
    minutos_retardo            integer     NOT NULL DEFAULT 0 CHECK (minutos_retardo >= 0),
    minutos_salida_anticipada  integer     NOT NULL DEFAULT 0 CHECK (minutos_salida_anticipada >= 0),
    calculado_en               timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_jornada_dia UNIQUE (empresa_id, empleado_id, fecha),
    FOREIGN KEY (empresa_id, empleado_id) REFERENCES empleado (empresa_id, empleado_id),
    FOREIGN KEY (empresa_id, sucursal_id) REFERENCES sucursal (empresa_id, sucursal_id),
    FOREIGN KEY (empresa_id, turno_id)    REFERENCES turno (empresa_id, turno_id),
    CHECK (salida IS NULL OR entrada IS NULL OR salida > entrada)
);

CREATE INDEX ix_jornada_dia_fecha ON jornada_dia (empresa_id, fecha);

-- ---------------------------------------------------------------------
-- Alertas para RH. Una por empleado, tipo y fecha de referencia
-- (el día, o el lunes de la semana en las alertas semanales).
-- ---------------------------------------------------------------------

CREATE TABLE alerta (
    alerta_id        bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id       bigint       NOT NULL REFERENCES empresa (empresa_id),
    empleado_id      bigint       NOT NULL,
    tipo             text         NOT NULL CHECK (tipo IN (
                         'EXTRA_CERCA_LIMITE',       -- semanal: 80 % del tope de extra
                         'EXTRA_SEMANAL_EXCEDIDA',   -- semanal: pasó el tope (art. 66), se paga al triple
                         'EXTRA_FUERA_DE_LEY',       -- semanal: pasó tope + excedente (art. 68)
                         'DIAS_EXTRA_EXCEDIDOS',     -- semanal: más días con extra de los permitidos
                         'EXTRA_DIARIA_EXCEDIDA',    -- diaria: más horas extra de las permitidas en un día
                         'JORNADA_DIARIA_EXCEDIDA',  -- diaria: más de 12 h entre ordinaria y extra
                         'SIN_SALIDA')),             -- diaria: el día cerró sin checada de salida
    fecha_referencia date         NOT NULL,
    detalle          text         NOT NULL,
    valor            numeric(6,2),
    limite           numeric(6,2),
    estado           text         NOT NULL DEFAULT 'ABIERTA' CHECK (estado IN ('ABIERTA', 'ATENDIDA', 'SIN_EFECTO')),
    nota             text,
    atendida_por     bigint,
    atendida_en      timestamptz,
    creado_en        timestamptz  NOT NULL DEFAULT now(),
    actualizado_en   timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uq_alerta UNIQUE (empresa_id, empleado_id, tipo, fecha_referencia),
    FOREIGN KEY (empresa_id, empleado_id)  REFERENCES empleado (empresa_id, empleado_id),
    FOREIGN KEY (empresa_id, atendida_por) REFERENCES usuario (empresa_id, usuario_id),
    CHECK ((atendida_por IS NULL) = (atendida_en IS NULL))
);

CREATE INDEX ix_alerta_estado ON alerta (empresa_id, estado, fecha_referencia DESC);

CREATE TRIGGER tg_alerta_actualizado BEFORE UPDATE ON alerta FOR EACH ROW EXECUTE FUNCTION fn_tocar_actualizado_en();

DO $$
DECLARE
    t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['jornada_dia', 'alerta']
    LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
        EXECUTE format('CREATE POLICY %I ON %I USING (empresa_id = app_empresa_id()) WITH CHECK (empresa_id = app_empresa_id())',
                       'pol_' || t, t);
    END LOOP;
END
$$;

-- ---------------------------------------------------------------------
-- Cierre del día: la tarea programada no tiene usuario ni empresa;
-- esta función le dice qué empresas recorrer (después fija cada una).
-- ---------------------------------------------------------------------

CREATE OR REPLACE FUNCTION empresas_activas()
    RETURNS SETOF bigint
    LANGUAGE sql STABLE SECURITY DEFINER
    SET search_path = public
AS $$
    SELECT empresa_id FROM empresa WHERE activo ORDER BY empresa_id
$$;

REVOKE ALL ON FUNCTION empresas_activas() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION empresas_activas() TO ${app_role};

-- jornada_dia es un cálculo: la app lo reescribe. alerta no se borra.
GRANT SELECT, INSERT, UPDATE, DELETE ON jornada_dia TO ${app_role};
GRANT SELECT, INSERT, UPDATE         ON alerta TO ${app_role};
GRANT USAGE ON ALL SEQUENCES IN SCHEMA public TO ${app_role};
