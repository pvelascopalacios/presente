-- Fase 7: administración de usuarios del panel.
-- Un usuario creado o restablecido por RH recibe una contraseña temporal y debe cambiarla al entrar.

ALTER TABLE usuario ADD COLUMN debe_cambiar_password boolean NOT NULL DEFAULT false;
ALTER TABLE usuario ADD COLUMN password_cambiado_en timestamptz;

COMMENT ON COLUMN usuario.debe_cambiar_password IS
    'true tras alta o restablecimiento: el panel solo permite cambiar la contraseña hasta que lo haga.';
