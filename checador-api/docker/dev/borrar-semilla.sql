-- Borra SOLO la empresa "Demo Reportes" (clave demo-reportes) y todo lo suyo. SOLO BD LOCAL.
--   docker cp docker/dev/borrar-semilla.sql checador-db:/tmp/borrar.sql
--   docker exec checador-db psql -U checador_owner -d checador -v ON_ERROR_STOP=1 -f /tmp/borrar.sql
-- (o ábrelo en pgAdmin, conectado a tu BD LOCAL, y ejecútalo con F5)
-- Apaga disparadores en esta transacción porque las checadas no se pueden borrar normalmente.
BEGIN;
DO $$
BEGIN
    IF NOT (SELECT rolsuper FROM pg_roles WHERE rolname = current_user) THEN
        RAISE EXCEPTION 'Corre este script como superusuario de tu BD local (checador_owner en docker).';
    END IF;
END $$;
SET LOCAL session_replication_role = replica;
DO $$
DECLARE
    v_emp bigint := (SELECT empresa_id FROM empresa WHERE clave = 'demo-reportes');
    t text;
BEGIN
    IF v_emp IS NULL THEN RAISE NOTICE 'No hay empresa Demo que borrar.'; RETURN; END IF;
    FOR t IN SELECT c.table_name FROM information_schema.columns c
             JOIN information_schema.tables tb ON tb.table_name = c.table_name AND tb.table_schema = c.table_schema
             WHERE c.table_schema = 'public' AND c.column_name = 'empresa_id'
               AND tb.table_type = 'BASE TABLE' AND c.table_name <> 'empresa'
    LOOP
        EXECUTE format('DELETE FROM %I WHERE empresa_id = $1', t) USING v_emp;
    END LOOP;
    DELETE FROM empresa WHERE empresa_id = v_emp;
    RAISE NOTICE 'Empresa Demo borrada (empresa %).', v_emp;
END $$;
COMMIT;
