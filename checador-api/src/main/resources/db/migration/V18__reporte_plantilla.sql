-- Plantillas del "Reporte a tu medida": qué columnas, en qué orden, con qué encabezado y formato.
-- Son de la empresa: las ven y usan todos sus usuarios de RH y su contador.
CREATE TABLE reporte_plantilla (
    reporte_plantilla_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id           bigint      NOT NULL REFERENCES empresa (empresa_id),
    nombre               text        NOT NULL CHECK (length(trim(nombre)) BETWEEN 2 AND 80),
    config               jsonb       NOT NULL,
    creado_en            timestamptz NOT NULL DEFAULT now(),
    actualizado_en       timestamptz NOT NULL DEFAULT now(),
    UNIQUE (empresa_id, reporte_plantilla_id)
);

CREATE UNIQUE INDEX ux_reporte_plantilla_nombre ON reporte_plantilla (empresa_id, lower(trim(nombre)));

CREATE TRIGGER tg_reporte_plantilla_actualizado BEFORE UPDATE ON reporte_plantilla
    FOR EACH ROW EXECUTE FUNCTION fn_tocar_actualizado_en();

ALTER TABLE reporte_plantilla ENABLE ROW LEVEL SECURITY;
CREATE POLICY pol_reporte_plantilla ON reporte_plantilla
    USING (empresa_id = app_empresa_id()) WITH CHECK (empresa_id = app_empresa_id());
GRANT SELECT, INSERT, UPDATE, DELETE ON reporte_plantilla TO ${app_role};
