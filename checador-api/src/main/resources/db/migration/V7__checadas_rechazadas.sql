-- Fase 6: checadas capturadas sin conexión que el servidor rechazó al sincronizar
-- (PIN incorrecto, empleado inactivo, más de 30 días…). Antes la tablet las descartaba
-- sin avisar; ahora quedan aquí para que RH las atienda (corrección o descarte).

CREATE TABLE checada_rechazada (
    checada_rechazada_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id       bigint       NOT NULL REFERENCES empresa (empresa_id),
    sucursal_id      bigint       NOT NULL,
    dispositivo_id   bigint       NOT NULL,
    offline_uuid     uuid         NOT NULL,
    metodo           text         NOT NULL CHECK (metodo IN ('PIN', 'FACIAL')),
    -- Se conoce si el número existe (PIN) o si la tablet reconoció a alguien (rostro).
    empleado_id      bigint,
    numero_empleado  text,
    ts_dispositivo   timestamptz  NOT NULL,
    motivo           text         NOT NULL,
    status_http      smallint     NOT NULL,
    foto_s3_key      text,
    estado           text         NOT NULL DEFAULT 'PENDIENTE' CHECK (estado IN ('PENDIENTE', 'CORREGIDA', 'DESCARTADA')),
    nota             text,
    atendida_por     bigint,
    atendida_en      timestamptz,
    creado_en        timestamptz  NOT NULL DEFAULT now(),
    actualizado_en   timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uq_checada_rechazada UNIQUE (empresa_id, offline_uuid),
    FOREIGN KEY (empresa_id, sucursal_id)    REFERENCES sucursal (empresa_id, sucursal_id),
    FOREIGN KEY (empresa_id, dispositivo_id) REFERENCES dispositivo (empresa_id, dispositivo_id),
    FOREIGN KEY (empresa_id, empleado_id)    REFERENCES empleado (empresa_id, empleado_id),
    FOREIGN KEY (empresa_id, atendida_por)   REFERENCES usuario (empresa_id, usuario_id),
    CHECK ((estado = 'PENDIENTE') = (atendida_en IS NULL)),
    CHECK ((atendida_por IS NULL) = (atendida_en IS NULL))
);

CREATE INDEX ix_checada_rechazada_estado ON checada_rechazada (empresa_id, estado, ts_dispositivo DESC);

CREATE TRIGGER tg_checada_rechazada_actualizado BEFORE UPDATE ON checada_rechazada
    FOR EACH ROW EXECUTE FUNCTION fn_tocar_actualizado_en();

ALTER TABLE checada_rechazada ENABLE ROW LEVEL SECURITY;
CREATE POLICY pol_checada_rechazada ON checada_rechazada
    USING (empresa_id = app_empresa_id()) WITH CHECK (empresa_id = app_empresa_id());

-- No se borra: es evidencia de que alguien intentó checar.
GRANT SELECT, INSERT, UPDATE ON checada_rechazada TO ${app_role};
GRANT USAGE ON ALL SEQUENCES IN SCHEMA public TO ${app_role};
