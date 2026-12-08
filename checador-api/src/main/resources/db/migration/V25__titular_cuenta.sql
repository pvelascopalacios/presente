-- Titular de la cuenta: un administrador de RH por empresa que responde por la cuenta.
-- Nadie lo puede desactivar ni quitarle el rol; solo él desactiva o quita el rol a otros administradores
-- y puede transferir la titularidad (el otro administrador la acepta). La consola la reasigna si hace falta.

ALTER TABLE empresa
    ADD COLUMN titular_usuario_id      bigint,
    ADD COLUMN titular_desde           timestamptz,
    ADD COLUMN titular_pendiente_id    bigint,
    ADD COLUMN titular_pendiente_desde timestamptz,
    ADD CONSTRAINT fk_empresa_titular FOREIGN KEY (empresa_id, titular_usuario_id)
        REFERENCES usuario (empresa_id, usuario_id),
    ADD CONSTRAINT fk_empresa_titular_pendiente FOREIGN KEY (empresa_id, titular_pendiente_id)
        REFERENCES usuario (empresa_id, usuario_id),
    ADD CONSTRAINT ck_empresa_titular_pendiente CHECK (titular_pendiente_id IS NULL OR titular_pendiente_id <> titular_usuario_id);

-- Empresas que ya existen: el administrador más antiguo (activo primero), que suele ser el del alta.
UPDATE empresa e
   SET titular_usuario_id = t.usuario_id,
       titular_desde = now()
  FROM (SELECT DISTINCT ON (u.empresa_id) u.empresa_id, u.usuario_id
          FROM usuario u
         WHERE u.rol = 'ADMIN_RH'
         ORDER BY u.empresa_id, u.activo DESC, u.usuario_id) t
 WHERE t.empresa_id = e.empresa_id
   AND e.titular_usuario_id IS NULL;

-- Empresas nuevas: el primer administrador que se crea (el del alta desde la consola) queda como titular.
CREATE OR REPLACE FUNCTION fn_titular_inicial() RETURNS trigger
    LANGUAGE plpgsql SECURITY DEFINER
    SET search_path = public
AS $$
BEGIN
    IF NEW.rol = 'ADMIN_RH' THEN
        UPDATE empresa
           SET titular_usuario_id = NEW.usuario_id, titular_desde = now()
         WHERE empresa_id = NEW.empresa_id AND titular_usuario_id IS NULL;
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER tg_usuario_titular_inicial AFTER INSERT ON usuario
    FOR EACH ROW EXECUTE FUNCTION fn_titular_inicial();

-- Respaldo en la base: el titular no se desactiva ni deja de ser administrador por ningún camino.
CREATE OR REPLACE FUNCTION fn_proteger_titular() RETURNS trigger
    LANGUAGE plpgsql SECURITY DEFINER
    SET search_path = public
AS $$
BEGIN
    IF (NEW.activo IS DISTINCT FROM true OR NEW.rol <> 'ADMIN_RH')
       AND EXISTS (SELECT 1 FROM empresa WHERE empresa_id = OLD.empresa_id AND titular_usuario_id = OLD.usuario_id) THEN
        RAISE EXCEPTION 'El titular de la cuenta no se puede desactivar ni dejar de ser administrador'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER tg_usuario_proteger_titular BEFORE UPDATE OF activo, rol ON usuario
    FOR EACH ROW EXECUTE FUNCTION fn_proteger_titular();
