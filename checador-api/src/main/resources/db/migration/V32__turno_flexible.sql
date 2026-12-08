-- =====================================================================
-- Checador · V32 turno flexible
--   · turno.horario_tipo:
--       FIJO   — como siempre: entrada y salida fijas, tolerancia, retardo y salida anticipada.
--       DIA    — horas al día con un rango de entrada (como el turno flexible de Buk). Retardo solo si entra
--                después de entrada_hasta; la extra cuenta al pasar minutos_dia.
--       SEMANA — horas a la semana (como el horario flexible semanal de Jibble). Sin retardos; la extra
--                cuenta desde que la semana pasa minutos_semana y se anota en el día en que ocurrió.
--   · En los flexibles, hora_entrada / hora_salida guardan la ventana de referencia (para el tablero en vivo
--     y el aviso de equipos): DIA = entrada_desde → entrada_hasta + horas + comida; SEMANA = 06:00 → 22:00.
--   · En todos se checa entrada y salida (registro obligatorio) y la extra pasa por la aprobación.
-- =====================================================================

ALTER TABLE turno
    ADD COLUMN horario_tipo   text     NOT NULL DEFAULT 'FIJO' CHECK (horario_tipo IN ('FIJO', 'DIA', 'SEMANA')),
    ADD COLUMN entrada_hasta  time,
    ADD COLUMN minutos_dia    smallint CHECK (minutos_dia BETWEEN 60 AND 960),
    ADD COLUMN minutos_semana smallint CHECK (minutos_semana BETWEEN 60 AND 4320);

ALTER TABLE turno
    ADD CONSTRAINT ck_turno_horario_tipo CHECK (
        horario_tipo = 'FIJO'
        OR (horario_tipo = 'DIA' AND minutos_dia IS NOT NULL AND entrada_hasta IS NOT NULL
            AND entrada_hasta >= hora_entrada)
        OR (horario_tipo = 'SEMANA' AND minutos_semana IS NOT NULL));
