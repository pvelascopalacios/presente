-- ---------------------------------------------------------------------
-- Solicitudes del formulario de la página principal (presentechecador.mx):
-- demostraciones, preguntas y soporte. Son posibles clientes, no datos de una empresa,
-- así que no llevan RLS; solo las usa el código de contacto (y después la consola).
-- Se conservan 12 meses salvo las que ya son clientes (ContactoLimpiezaJob).
-- ---------------------------------------------------------------------

CREATE TABLE solicitud_contacto (
    solicitud_id   bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    motivo         text        NOT NULL CHECK (motivo IN ('DEMO', 'PREGUNTA', 'SOPORTE')),
    nombre         text        NOT NULL CHECK (length(nombre) BETWEEN 2 AND 120),
    empresa        text        NOT NULL CHECK (length(empresa) BETWEEN 1 AND 160),
    telefono       text        NOT NULL CHECK (length(telefono) BETWEEN 8 AND 30),
    correo         text        CHECK (correo IS NULL OR length(correo) <= 160),
    empleados      text        CHECK (empleados IS NULL OR empleados IN ('1-5', '6-10', '11-25', '26-50', '50+')),
    mensaje        text        CHECK (mensaje IS NULL OR length(mensaje) <= 2000),
    estado         text        NOT NULL DEFAULT 'NUEVA'
                               CHECK (estado IN ('NUEVA', 'CONTACTADA', 'CLIENTE', 'DESCARTADA')),
    correo_enviado boolean     NOT NULL DEFAULT false,
    creada_en      timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX ix_solicitud_contacto_creada ON solicitud_contacto (creada_en DESC);

GRANT SELECT, INSERT, UPDATE, DELETE ON solicitud_contacto TO ${app_role};
