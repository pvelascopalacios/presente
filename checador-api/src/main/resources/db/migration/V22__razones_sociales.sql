-- =====================================================================
-- Razones sociales y registros patronales (IMSS), y datos de seguridad
-- social del empleado (NSS, CURP, RFC).
--   razón social  = quién paga (patrón), con su RFC.
--   registro patronal = clave del IMSS de ese patrón (11 caracteres); una
--   razón social puede tener varios.
--   sucursal → registro patronal por defecto; el empleado puede tener uno propio.
-- Nada de esto es obligatorio: sin capturarlo, todo funciona como antes.
-- =====================================================================

CREATE TABLE razon_social (
    razon_social_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id      bigint      NOT NULL REFERENCES empresa (empresa_id),
    nombre          text        NOT NULL CHECK (length(trim(nombre)) BETWEEN 2 AND 200),
    rfc             text        CHECK (rfc IS NULL OR rfc ~ '^[A-ZÑ&]{3,4}[0-9]{6}[A-Z0-9]{3}$'),
    principal       boolean     NOT NULL DEFAULT false,
    activo          boolean     NOT NULL DEFAULT true,
    creado_en       timestamptz NOT NULL DEFAULT now(),
    actualizado_en  timestamptz NOT NULL DEFAULT now(),
    UNIQUE (empresa_id, razon_social_id)
);
CREATE UNIQUE INDEX ux_razon_social_principal ON razon_social (empresa_id) WHERE principal;
CREATE UNIQUE INDEX ux_razon_social_rfc ON razon_social (empresa_id, rfc) WHERE rfc IS NOT NULL;

CREATE TRIGGER tg_razon_social_actualizado BEFORE UPDATE ON razon_social
    FOR EACH ROW EXECUTE FUNCTION fn_tocar_actualizado_en();

CREATE TABLE registro_patronal (
    registro_patronal_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id           bigint      NOT NULL,
    razon_social_id      bigint      NOT NULL,
    clave                text        NOT NULL CHECK (clave ~ '^[A-Z][0-9]{10}$'),
    descripcion          text        CHECK (descripcion IS NULL OR length(descripcion) <= 120),
    activo               boolean     NOT NULL DEFAULT true,
    creado_en            timestamptz NOT NULL DEFAULT now(),
    UNIQUE (empresa_id, registro_patronal_id),
    UNIQUE (empresa_id, clave),
    FOREIGN KEY (empresa_id, razon_social_id) REFERENCES razon_social (empresa_id, razon_social_id)
);

ALTER TABLE razon_social ENABLE ROW LEVEL SECURITY;
CREATE POLICY pol_razon_social ON razon_social
    USING (empresa_id = app_empresa_id()) WITH CHECK (empresa_id = app_empresa_id());
ALTER TABLE registro_patronal ENABLE ROW LEVEL SECURITY;
CREATE POLICY pol_registro_patronal ON registro_patronal
    USING (empresa_id = app_empresa_id()) WITH CHECK (empresa_id = app_empresa_id());
GRANT SELECT, INSERT, UPDATE ON razon_social TO ${app_role};
GRANT SELECT, INSERT, UPDATE ON registro_patronal TO ${app_role};

-- La razón social de cada empresa queda como la principal.
INSERT INTO razon_social (empresa_id, nombre, rfc, principal)
SELECT empresa_id, razon_social, rfc, true FROM empresa;

-- Sucursal: registro patronal por defecto.
ALTER TABLE sucursal ADD COLUMN registro_patronal_id bigint;
ALTER TABLE sucursal ADD CONSTRAINT fk_sucursal_registro_patronal
    FOREIGN KEY (empresa_id, registro_patronal_id) REFERENCES registro_patronal (empresa_id, registro_patronal_id);

-- Empleado: registro propio (si no, el de su sucursal) y datos de seguridad social.
ALTER TABLE empleado
    ADD COLUMN registro_patronal_id bigint,
    ADD COLUMN nss  text CHECK (nss IS NULL OR nss ~ '^[0-9]{11}$'),
    ADD COLUMN curp text CHECK (curp IS NULL OR curp ~ '^[A-Z][AEIOUX][A-Z]{2}[0-9]{6}[HMX][A-Z]{5}[A-Z0-9][0-9]$'),
    ADD COLUMN rfc  text CHECK (rfc IS NULL OR rfc ~ '^[A-ZÑ&]{4}[0-9]{6}[A-Z0-9]{3}$');
ALTER TABLE empleado ADD CONSTRAINT fk_empleado_registro_patronal
    FOREIGN KEY (empresa_id, registro_patronal_id) REFERENCES registro_patronal (empresa_id, registro_patronal_id);
CREATE UNIQUE INDEX ux_empleado_nss ON empleado (empresa_id, nss) WHERE nss IS NOT NULL;
CREATE UNIQUE INDEX ux_empleado_curp ON empleado (empresa_id, curp) WHERE curp IS NOT NULL;

-- Registro patronal que le toca a cada empleado (el suyo o el de su sucursal), con su razón social.
CREATE VIEW v_empleado_fiscal WITH (security_invoker = true) AS
SELECT e.empresa_id, e.empleado_id,
       rp.registro_patronal_id, rp.clave AS registro_patronal,
       rs.razon_social_id, rs.nombre AS razon_social, rs.rfc AS rfc_patron,
       e.nss, e.curp, e.rfc,
       (e.registro_patronal_id IS NOT NULL) AS registro_propio
FROM empleado e
JOIN sucursal s ON s.empresa_id = e.empresa_id AND s.sucursal_id = e.sucursal_id
LEFT JOIN registro_patronal rp
       ON rp.empresa_id = e.empresa_id
      AND rp.registro_patronal_id = coalesce(e.registro_patronal_id, s.registro_patronal_id)
LEFT JOIN razon_social rs ON rs.empresa_id = rp.empresa_id AND rs.razon_social_id = rp.razon_social_id;
GRANT SELECT ON v_empleado_fiscal TO ${app_role};
