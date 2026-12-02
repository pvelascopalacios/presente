-- =====================================================================
-- Checador · V11 conservación después de la baja
--   Art. 804 LFT: los controles de asistencia se conservan el último año y un año después de la baja.
--   Las checadas nunca se borran. Pasado ese plazo, RH puede depurar las fotos de evidencia:
--   se borran de S3 y aquí queda cuándo (las checadas anteriores a esa fecha ya no muestran foto).
-- =====================================================================

ALTER TABLE empleado ADD COLUMN fotos_depuradas_en timestamptz;
