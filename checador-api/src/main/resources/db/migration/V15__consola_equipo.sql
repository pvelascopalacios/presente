-- =====================================================================
-- Checador · V15 usuarios de la consola con rol
--   · plataforma_admin.rol: DUENO (todo, incluido el equipo de la consola), COBRANZA (planes, pagos,
--     equipos rentados o propios, suspender), SOPORTE (restablecer acceso de RH, contadoras) o
--     VENTAS (dar de alta empresas). Todos ven la lista de empresas. Los que ya existen quedan DUENO.
--   · debe_cambiar_password: el usuario nuevo o con contraseña restablecida la cambia al entrar.
--   · consola_actividad: quién hizo qué en la consola (pagos, planes, suspensiones, accesos…).
-- =====================================================================

ALTER TABLE plataforma_admin
    ADD COLUMN rol text NOT NULL DEFAULT 'DUENO' CHECK (rol IN ('DUENO', 'COBRANZA', 'SOPORTE', 'VENTAS')),
    ADD COLUMN debe_cambiar_password boolean NOT NULL DEFAULT false,
    ADD COLUMN creado_por bigint REFERENCES plataforma_admin (admin_id);

CREATE TABLE consola_actividad (
    consola_actividad_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    admin_id             bigint      NOT NULL REFERENCES plataforma_admin (admin_id),
    accion               text        NOT NULL,
    empresa_id           bigint      REFERENCES empresa (empresa_id),
    detalle              text        CHECK (detalle IS NULL OR length(detalle) <= 500),
    creado_en            timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX ix_consola_actividad_creado ON consola_actividad (creado_en DESC);

CREATE TRIGGER tg_consola_actividad_inalterable BEFORE UPDATE OR DELETE ON consola_actividad
    FOR EACH ROW EXECUTE FUNCTION fn_bloquear_cambios();

GRANT SELECT, INSERT ON consola_actividad TO ${app_role};
