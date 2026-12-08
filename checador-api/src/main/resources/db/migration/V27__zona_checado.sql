-- =====================================================================
-- Checador · V27 zona de checado (geocerca) por sucursal
--   · sucursal.latitud / longitud: dónde está la sucursal (null = sin capturar).
--   · sucursal.zona_radio_m: radio en metros alrededor de ese punto (50 a 5000).
--   · sucursal.zona_modo: qué pasa si un celular checa fuera de la zona.
--       APAGADA  → no se revisa.
--       MARCAR   → la checada cuenta y pasa a "por revisar".
--       BLOQUEAR → el celular no deja checar; si la checada llega igual (sin conexión o app
--                  anterior), se registra y se marca.
--     Solo aplica a celulares (personales y de cuadrilla); la tablet fija no lleva GPS.
--   · checada_ubicacion.zona / distancia_m / zona_radio_m: el resultado al momento de checar.
--     Se guarda con la ubicación (inalterable): si después mueven la zona, la checada conserva
--     contra qué se midió.
-- =====================================================================

ALTER TABLE sucursal
    ADD COLUMN latitud      numeric(9,6) CHECK (latitud BETWEEN -90 AND 90),
    ADD COLUMN longitud     numeric(9,6) CHECK (longitud BETWEEN -180 AND 180),
    ADD COLUMN zona_radio_m integer NOT NULL DEFAULT 150 CHECK (zona_radio_m BETWEEN 50 AND 5000),
    ADD COLUMN zona_modo    text    NOT NULL DEFAULT 'APAGADA' CHECK (zona_modo IN ('APAGADA', 'MARCAR', 'BLOQUEAR'));

ALTER TABLE sucursal
    ADD CONSTRAINT ck_sucursal_coordenadas CHECK ((latitud IS NULL) = (longitud IS NULL)),
    ADD CONSTRAINT ck_sucursal_zona_con_punto CHECK (zona_modo = 'APAGADA' OR latitud IS NOT NULL);

ALTER TABLE checada_ubicacion
    ADD COLUMN zona         text CHECK (zona IN ('DENTRO', 'FUERA', 'IMPRECISA')),
    ADD COLUMN distancia_m  numeric(9,1) CHECK (distancia_m >= 0),
    ADD COLUMN zona_radio_m integer CHECK (zona_radio_m > 0);

-- Intento que el celular no dejó pasar por estar fuera de la zona: queda en "No se registraron"
-- con método UBICACION (todavía no hubo rostro ni PIN).
ALTER TABLE checada_rechazada DROP CONSTRAINT checada_rechazada_metodo_check;
ALTER TABLE checada_rechazada
    ADD CONSTRAINT checada_rechazada_metodo_check CHECK (metodo IN ('PIN', 'FACIAL', 'UBICACION'));
