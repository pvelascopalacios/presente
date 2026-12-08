-- Prueba de vida al checar con rostro: la tablet pide un gesto al azar (parpadear, voltear o sonreír)
-- para descartar fotos y videos. Todo se decide en el equipo; aquí se guarda la configuración y qué gesto pasó.

-- APAGADA: solo rostro. SOSPECHA: el gesto se pide si algo se ve raro (y de vez en cuando al azar).
-- SIEMPRE: en cada checada con rostro.
ALTER TABLE empresa
    ADD COLUMN prueba_vida text NOT NULL DEFAULT 'SOSPECHA'
        CHECK (prueba_vida IN ('APAGADA', 'SOSPECHA', 'SIEMPRE'));

-- NULL = la sucursal usa lo de la empresa.
ALTER TABLE sucursal
    ADD COLUMN prueba_vida text CHECK (prueba_vida IN ('APAGADA', 'SOSPECHA', 'SIEMPRE'));

-- Gesto que se pasó al checar (NULL: no se pidió). No entra en el hash: la cadena de folios no cambia.
ALTER TABLE checada
    ADD COLUMN prueba_vida text CHECK (prueba_vida IN ('PARPADEO', 'GIRO', 'SONRISA'));
