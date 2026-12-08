-- =====================================================================
-- Checador · V31 gafete con QR
--   · empresa.gafete_activo: se puede checar mostrando el gafete a la tablet o al celular de cuadrilla.
--   · empleado_gafete: el gafete vigente de cada empleado y los anteriores (reponer anula el anterior).
--     El QR lleva un código secreto, no el número de empleado. Se guarda su huella (SHA-256) para
--     identificarlo y el código cifrado para volver a imprimir la misma credencial.
--   · empleado.foto_credencial_key: foto para la credencial impresa (la sube RH o se toma de una checada).
--     No es la plantilla biométrica: es la foto que se imprime.
--   · checada.metodo y checada_rechazada.metodo admiten GAFETE.
-- =====================================================================

ALTER TABLE empresa
    ADD COLUMN gafete_activo boolean NOT NULL DEFAULT false;

ALTER TABLE empleado
    ADD COLUMN foto_credencial_key text;

CREATE TABLE empleado_gafete (
    empresa_id    bigint      NOT NULL REFERENCES empresa (empresa_id),
    empleado_id   bigint      NOT NULL,
    version       integer     NOT NULL CHECK (version > 0),
    token_hash    text        NOT NULL CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    token_cifrado bytea       NOT NULL,
    creado_en     timestamptz NOT NULL DEFAULT now(),
    creado_por    bigint,
    revocado_en   timestamptz,
    PRIMARY KEY (empresa_id, empleado_id, version),
    FOREIGN KEY (empresa_id, empleado_id) REFERENCES empleado (empresa_id, empleado_id),
    FOREIGN KEY (empresa_id, creado_por) REFERENCES usuario (empresa_id, usuario_id)
);

CREATE UNIQUE INDEX ux_empleado_gafete_vigente ON empleado_gafete (empresa_id, empleado_id) WHERE revocado_en IS NULL;
CREATE UNIQUE INDEX ux_empleado_gafete_hash ON empleado_gafete (token_hash);

ALTER TABLE empleado_gafete ENABLE ROW LEVEL SECURITY;
CREATE POLICY pol_empleado_gafete ON empleado_gafete
    USING (empresa_id = app_empresa_id()) WITH CHECK (empresa_id = app_empresa_id());
GRANT SELECT, INSERT, UPDATE ON empleado_gafete TO ${app_role};

ALTER TABLE checada DROP CONSTRAINT checada_metodo_check;
ALTER TABLE checada
    ADD CONSTRAINT checada_metodo_check CHECK (metodo IN ('FACIAL', 'PIN', 'GAFETE', 'CORRECCION'));

ALTER TABLE checada_rechazada DROP CONSTRAINT checada_rechazada_metodo_check;
ALTER TABLE checada_rechazada
    ADD CONSTRAINT checada_rechazada_metodo_check CHECK (metodo IN ('PIN', 'FACIAL', 'GAFETE', 'UBICACION'));
