-- Seguimiento de las solicitudes del formulario desde la consola: nota interna y último cambio.
ALTER TABLE solicitud_contacto
    ADD COLUMN nota           text        CHECK (nota IS NULL OR length(nota) <= 2000),
    ADD COLUMN actualizada_en timestamptz,
    ADD COLUMN actualizada_por bigint REFERENCES plataforma_admin (admin_id) ON DELETE SET NULL;

CREATE INDEX ix_solicitud_contacto_estado ON solicitud_contacto (estado);
