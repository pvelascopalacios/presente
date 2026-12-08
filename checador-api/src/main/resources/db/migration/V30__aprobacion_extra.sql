-- =====================================================================
-- Checador · V30 aprobación de horas extra
--   · empresa.extra_requiere_aprobacion: false = como siempre (toda la extra va a nómina);
--     true = la extra queda por aprobar y solo pasa a nómina lo que el jefe aprueba.
--   · extra_revision: lo que el jefe decidió sobre la extra de un día. Se guarda contra cuántos minutos
--     había calculados: si una corrección cambia la extra de ese día, vuelve a quedar por aprobar.
--   · jornada_dia.extra_estado: null (no se pide aprobación), POR_APROBAR, APROBADA, PARCIAL o NO_AUTORIZADA.
--     jornada_dia.minutos_extra_aprobados: lo que pasa a nómina cuando hay estado.
--     minutos_extra sigue siendo el tiempo extra real (el registro y los topes legales no cambian).
-- =====================================================================

ALTER TABLE empresa
    ADD COLUMN extra_requiere_aprobacion boolean NOT NULL DEFAULT false;

CREATE TABLE extra_revision (
    empresa_id         bigint      NOT NULL REFERENCES empresa (empresa_id),
    empleado_id        bigint      NOT NULL,
    fecha              date        NOT NULL,
    minutos_calculados integer     NOT NULL CHECK (minutos_calculados > 0),
    minutos_aprobados  integer     NOT NULL CHECK (minutos_aprobados >= 0),
    estado             text        NOT NULL CHECK (estado IN ('APROBADA', 'PARCIAL', 'NO_AUTORIZADA')),
    motivo             text        CHECK (motivo IS NULL OR length(motivo) <= 300),
    revisado_por       bigint      NOT NULL,
    revisado_en        timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (empresa_id, empleado_id, fecha),
    FOREIGN KEY (empresa_id, empleado_id) REFERENCES empleado (empresa_id, empleado_id),
    FOREIGN KEY (empresa_id, revisado_por) REFERENCES usuario (empresa_id, usuario_id),
    CHECK (minutos_aprobados <= minutos_calculados)
);

ALTER TABLE extra_revision ENABLE ROW LEVEL SECURITY;
CREATE POLICY pol_extra_revision ON extra_revision
    USING (empresa_id = app_empresa_id()) WITH CHECK (empresa_id = app_empresa_id());
GRANT SELECT, INSERT, UPDATE ON extra_revision TO ${app_role};

ALTER TABLE jornada_dia
    ADD COLUMN extra_estado text CHECK (extra_estado IN ('POR_APROBAR', 'APROBADA', 'PARCIAL', 'NO_AUTORIZADA')),
    ADD COLUMN minutos_extra_aprobados integer CHECK (minutos_extra_aprobados >= 0);

CREATE INDEX ix_jornada_dia_extra_por_aprobar ON jornada_dia (empresa_id, fecha)
    WHERE extra_estado = 'POR_APROBAR';
