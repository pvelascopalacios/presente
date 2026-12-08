-- Detección de ubicación falsa en checadas desde celular.
-- simulada: Android avisó que la ubicación venía de una app que la inventa (NULL = la app no lo mandó:
-- versión anterior o iPhone). La revisión del salto imposible y de la ubicación vieja se hace al registrar
-- y queda en checada.motivo_revision; aquí solo se guarda el dato del celular.
ALTER TABLE checada_ubicacion ADD COLUMN simulada boolean;

