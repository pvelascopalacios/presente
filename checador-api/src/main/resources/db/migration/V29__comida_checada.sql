-- =====================================================================
-- Checador · V29 comida checada
--   · turno.comida_modo: FIJA (se descuenta comida_min, como siempre) o CHECADA (se checa salida y regreso).
--   · turno.comida_tolerancia_min: minutos de gracia al regresar antes de marcar "comida larga".
--   · turno.comida_desde / comida_hasta: entre qué horas se sale a comer. Una salida en ese rango, antes
--     del fin del turno, es la salida a comer; la siguiente entrada es el regreso.
--   · jornada_dia.comida_inicio / comida_fin: la comida checada del día.
--   · jornada_dia.minutos_comida_exceso: minutos de más sobre la comida del turno (0 si estuvo dentro de la tolerancia).
--   · jornada_dia.comida_no_checada: turno con comida checada, pero solo checó entrada y salida (se descontó fija).
-- Las checadas no cambian: todo se deduce de entradas y salidas normales.
-- =====================================================================

ALTER TABLE turno
    ADD COLUMN comida_modo           text     NOT NULL DEFAULT 'FIJA' CHECK (comida_modo IN ('FIJA', 'CHECADA')),
    ADD COLUMN comida_tolerancia_min smallint NOT NULL DEFAULT 10 CHECK (comida_tolerancia_min BETWEEN 0 AND 60),
    ADD COLUMN comida_desde          time,
    ADD COLUMN comida_hasta          time;

ALTER TABLE turno
    ADD CONSTRAINT ck_turno_comida_checada
        CHECK (comida_modo = 'FIJA' OR (comida_desde IS NOT NULL AND comida_hasta IS NOT NULL AND comida_min > 0));

ALTER TABLE jornada_dia
    ADD COLUMN comida_inicio         timestamptz,
    ADD COLUMN comida_fin            timestamptz,
    ADD COLUMN minutos_comida_exceso integer NOT NULL DEFAULT 0 CHECK (minutos_comida_exceso >= 0),
    ADD COLUMN comida_no_checada     boolean NOT NULL DEFAULT false;
