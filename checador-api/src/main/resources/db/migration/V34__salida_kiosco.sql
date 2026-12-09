-- =====================================================================
-- Checador · V34 PIN para salir del modo kiosco
--   RH configura un PIN (4 a 8 dígitos) para sacar la app de la tablet del modo kiosco por un rato
--   (conectar el Wi-Fi, actualizar). Se guarda solo su huella PBKDF2 ("pbkdf2-sha256$iteraciones$sal$huella"),
--   nunca el PIN. La misma huella viaja a las tablets para revisarlo sin internet.
--   Sin PIN configurado, las tablets siguen fijas como siempre.
-- =====================================================================

ALTER TABLE empresa
    ADD COLUMN kiosco_salida      text,
    ADD COLUMN kiosco_salida_en   timestamptz,
    ADD COLUMN kiosco_salida_por  bigint;
