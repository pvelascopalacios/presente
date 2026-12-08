-- =====================================================================================
-- SOLO PARA DESARROLLO / PRUEBAS. NUNCA EN PRODUCCIÓN.
-- Borra las checadas que llegaron HOY (hora de México) de TODAS las empresas de esta base,
-- con sus ubicaciones, revisiones, objeciones, correcciones y avisos de enterado,
-- y los intentos de "No se registraron" de hoy.
-- En producción las checadas no se borran: se anulan desde el panel (queda la evidencia).
--
-- Cómo correrlo (PowerShell, en la carpeta checador-api):
--   Get-Content dev\borrar-checadas-de-hoy.sql | docker exec -i checador-db psql -U checador_owner -d checador
-- Después, en el panel: Configuración → Recalcular jornadas (de hoy a hoy).
-- =====================================================================================
BEGIN;

-- Apaga los candados de "registro inalterable" y las llaves foráneas solo en esta transacción.
SET LOCAL session_replication_role = replica;

-- Lo que entró al servidor hoy: es el final de la cadena de folios, así la cadena sigue íntegra.
CREATE TEMP TABLE borrar ON COMMIT DROP AS
SELECT checada_id, correccion_id
FROM checada
WHERE ts_servidor >= (date_trunc('day', now() AT TIME ZONE 'America/Mexico_City') AT TIME ZONE 'America/Mexico_City');

CREATE TEMP TABLE corr ON COMMIT DROP AS
SELECT checada_correccion_id
FROM checada_correccion
WHERE checada_id IN (SELECT checada_id FROM borrar)
   OR reemplaza_checada_id IN (SELECT checada_id FROM borrar)
   OR checada_correccion_id IN (SELECT correccion_id FROM borrar WHERE correccion_id IS NOT NULL);

SELECT (SELECT count(*) FROM borrar) AS checadas_a_borrar, (SELECT count(*) FROM corr) AS correcciones_a_borrar;

DELETE FROM correccion_enterado WHERE checada_correccion_id IN (SELECT checada_correccion_id FROM corr);
DELETE FROM checada_ubicacion   WHERE checada_id IN (SELECT checada_id FROM borrar);
DELETE FROM checada_revision    WHERE checada_id IN (SELECT checada_id FROM borrar);
DELETE FROM checada_objecion    WHERE checada_id IN (SELECT checada_id FROM borrar);
DELETE FROM checada             WHERE checada_id IN (SELECT checada_id FROM borrar);
DELETE FROM checada_correccion  WHERE checada_correccion_id IN (SELECT checada_correccion_id FROM corr);

-- "No se registraron" de hoy (incluye los intentos de la prueba de vida).
DELETE FROM checada_rechazada
WHERE creado_en >= (date_trunc('day', now() AT TIME ZONE 'America/Mexico_City') AT TIME ZONE 'America/Mexico_City');

COMMIT;

-- Comprueba que la cadena de folios sigue íntegra (debe decir integra = t en cada empresa).
SELECT e.clave, v.*
FROM empresa e,
     LATERAL (SELECT set_config('app.empresa_id', e.empresa_id::text, false)) s,
     LATERAL checada_verificar_cadena() v;
