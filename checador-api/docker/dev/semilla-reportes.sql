-- =====================================================================================
-- Datos de prueba para REPORTES · SOLO PARA TU BD LOCAL (docker compose, puerto 5435)
-- =====================================================================================
-- Crea la empresa "Demo Reportes" (clave demo-reportes) con 2 sucursales, 5 turnos,
-- un rol rotativo, 20 empleados ficticios, checadas del 2 nov al 13 dic de 2026,
-- incidencias y el festivo del 16 de noviembre.
--
-- Cómo correrlo (desde la carpeta checador-api):
--   docker cp docker/dev/semilla-reportes.sql checador-db:/tmp/semilla.sql
--   docker exec checador-db psql -U checador_owner -d checador -v ON_ERROR_STOP=1 -f /tmp/semilla.sql
-- (o ábrelo en pgAdmin, conectado a tu BD LOCAL, y ejecútalo con F5)
--
-- Después recalcula las jornadas (ver LEEME-semilla.txt).
--
-- Por qué desactiva los disparadores: la BD rechaza checadas de más de 30 días y no deja
-- borrarlas (así debe ser en producción). Aquí se apagan SOLO durante esta transacción y la
-- cadena de folios y hashes se arma con la misma función checada_hash del disparador.
-- Si se vuelve a correr, primero borra la empresa Demo anterior. No toca otras empresas.
-- =====================================================================================

BEGIN;

-- Candado: no correr fuera de un servidor local.
DO $$
BEGIN
    -- En RDS no hay superusuario: además, el SET session_replication_role de abajo fallaría ahí.
    IF NOT (SELECT rolsuper FROM pg_roles WHERE rolname = current_user) THEN
        RAISE EXCEPTION 'Corre este script como superusuario de tu BD local (checador_owner en docker).';
    END IF;
    IF host(inet_server_addr()) LIKE '172.31.%' OR current_setting('server_version') ~ 'rds' THEN
        RAISE EXCEPTION 'Este script es solo para tu BD local. Servidor: %', inet_server_addr();
    END IF;
END $$;

SET LOCAL session_replication_role = replica;   -- apaga disparadores y llaves foráneas en esta transacción
SET LOCAL TIME ZONE 'America/Mexico_City';

-- 0) Borra la Demo anterior, si existe -------------------------------------------------
DO $$
DECLARE
    v_emp bigint := (SELECT empresa_id FROM empresa WHERE clave = 'demo-reportes');
    t text;
BEGIN
    IF v_emp IS NULL THEN RETURN; END IF;
    FOR t IN SELECT c.table_name FROM information_schema.columns c
             JOIN information_schema.tables tb ON tb.table_name = c.table_name AND tb.table_schema = c.table_schema
             WHERE c.table_schema = 'public' AND c.column_name = 'empresa_id'
               AND tb.table_type = 'BASE TABLE' AND c.table_name <> 'empresa'
    LOOP
        EXECUTE format('DELETE FROM %I WHERE empresa_id = $1', t) USING v_emp;
    END LOOP;
    DELETE FROM empresa WHERE empresa_id = v_emp;
    RAISE NOTICE 'Se borró la Demo anterior (empresa %).', v_emp;
END $$;

-- 1) Catálogos --------------------------------------------------------------------------
DO $$
DECLARE
    v_e bigint; S1 bigint; S2 bigint; D1 bigint; D2 bigint; U bigint; RS bigint; RP bigint;
    A_ADM bigint; A_VEN bigint; A_ALM bigint; P_AUX bigint; P_VEN bigint; P_ALM bigint; P_SUP bigint;
    T_MAT bigint; T_VES bigint; T_OFI bigint; T_NOC bigint; T_VCO bigint; ROL bigint; GRP bigint;
    -- Hashes bcrypt(12): contraseña del admin = Demo2026!  ·  PIN de todos = 1234
    H_ADMIN constant text := '$2a$12$NHc6Ix19nAltNCtj6x.gjeWFmD1jNHj5tuxB2jTUkBoyrhudwCJCa';
    H_PIN   constant text := '$2a$12$QK3T/YUiyosvs350k8tSse3PqKyTVCvTZO2TfPJ2fP7tFCPsnK.XS';
    nombres text[] := ARRAY['Ana','Luis','María','Jorge','Sofía','Pedro','Lucía','Carlos','Elena','Miguel',
                            'Rosa','Javier','Daniela','Raúl','Paola','Héctor','Fernanda','Andrés','Claudia','Iván'];
    paternos text[] := ARRAY['García','López','Martínez','Hernández','Pérez','Sánchez','Ramírez','Cruz','Flores','Gómez',
                             'Morales','Vázquez','Jiménez','Reyes','Díaz','Torres','Ruiz','Mendoza','Aguilar','Ortiz'];
    i int; v_suc bigint; v_area bigint; v_pue bigint; v_ing date; v_baja date; v_emp bigint;
BEGIN
    INSERT INTO empresa (clave, razon_social, nombre_comercial, zona_horaria, prueba_vida)
    VALUES ('demo-reportes', 'Demo Reportes SA de CV', 'Demo Reportes', 'America/Mexico_City', 'APAGADA')
    RETURNING empresa_id INTO v_e;

    -- El disparador de tipos de incidencia está apagado: se llama a mano.
    PERFORM fn_tipos_incidencia_iniciales(v_e);

    INSERT INTO empresa_suscripcion (empresa_id, plan, proximo_cobro, notas)
    VALUES (v_e, 'PYME', DATE '2027-12-31', 'Empresa de prueba local');

    INSERT INTO razon_social (empresa_id, nombre, rfc, principal)
    VALUES (v_e, 'Demo Reportes SA de CV', 'DRE260101AB1', true) RETURNING razon_social_id INTO RS;
    INSERT INTO registro_patronal (empresa_id, razon_social_id, clave, descripcion)
    VALUES (v_e, RS, 'Y1234567890', 'Registro de prueba') RETURNING registro_patronal_id INTO RP;

    INSERT INTO sucursal (empresa_id, nombre, direccion, registro_patronal_id)
    VALUES (v_e, 'Centro', 'Av. Independencia 100, Oaxaca', RP) RETURNING sucursal_id INTO S1;
    INSERT INTO sucursal (empresa_id, nombre, direccion, registro_patronal_id)
    VALUES (v_e, 'Norte', 'Calz. Héroes 250, Oaxaca', RP) RETURNING sucursal_id INTO S2;

    INSERT INTO dispositivo (empresa_id, sucursal_id, codigo, nombre, tipo, propiedad)
    VALUES (v_e, S1, 'DEMO-CENTRO', 'Tablet Centro (demo)', 'TABLET', 'RENTA') RETURNING dispositivo_id INTO D1;
    INSERT INTO dispositivo (empresa_id, sucursal_id, codigo, nombre, tipo, propiedad)
    VALUES (v_e, S2, 'DEMO-NORTE', 'Tablet Norte (demo)', 'TABLET', 'RENTA') RETURNING dispositivo_id INTO D2;

    INSERT INTO area (empresa_id, nombre) VALUES (v_e, 'Administración') RETURNING area_id INTO A_ADM;
    INSERT INTO area (empresa_id, nombre) VALUES (v_e, 'Ventas') RETURNING area_id INTO A_VEN;
    INSERT INTO area (empresa_id, nombre) VALUES (v_e, 'Almacén') RETURNING area_id INTO A_ALM;
    INSERT INTO puesto (empresa_id, nombre) VALUES (v_e, 'Auxiliar administrativo') RETURNING puesto_id INTO P_AUX;
    INSERT INTO puesto (empresa_id, nombre) VALUES (v_e, 'Vendedor') RETURNING puesto_id INTO P_VEN;
    INSERT INTO puesto (empresa_id, nombre) VALUES (v_e, 'Almacenista') RETURNING puesto_id INTO P_ALM;
    INSERT INTO puesto (empresa_id, nombre) VALUES (v_e, 'Supervisor') RETURNING puesto_id INTO P_SUP;

    INSERT INTO usuario (empresa_id, correo, password_hash, rol, nombre_mostrado)
    VALUES (v_e, 'admin@demo-reportes.test', H_ADMIN, 'ADMIN_RH', 'Admin Demo') RETURNING usuario_id INTO U;
    UPDATE empresa SET titular_usuario_id = U, titular_desde = now() WHERE empresa_id = v_e;

    -- Turnos (dia_semana: 1 = lunes … 7 = domingo)
    INSERT INTO turno (empresa_id, nombre, hora_entrada, hora_salida, tolerancia_min, comida_min)
    VALUES (v_e, 'Matutino', '09:00', '18:00', 10, 60) RETURNING turno_id INTO T_MAT;
    INSERT INTO turno (empresa_id, nombre, hora_entrada, hora_salida, tolerancia_min, comida_min)
    VALUES (v_e, 'Vespertino', '14:00', '22:00', 10, 30) RETURNING turno_id INTO T_VES;
    INSERT INTO turno (empresa_id, nombre, hora_entrada, hora_salida, tolerancia_min, comida_min,
                       comida_modo, comida_tolerancia_min, comida_desde, comida_hasta)
    VALUES (v_e, 'Oficina (comida checada)', '08:30', '17:30', 10, 60, 'CHECADA', 10, '13:00', '15:00')
    RETURNING turno_id INTO T_OFI;
    INSERT INTO turno (empresa_id, nombre, hora_entrada, hora_salida, tolerancia_min, comida_min)
    VALUES (v_e, 'Nocturno', '22:00', '05:30', 10, 30) RETURNING turno_id INTO T_NOC;
    INSERT INTO turno (empresa_id, nombre, hora_entrada, hora_salida, tolerancia_min, comida_min)
    VALUES (v_e, 'Viernes corto', '09:00', '17:00', 10, 60) RETURNING turno_id INTO T_VCO;

    INSERT INTO turno_dia (empresa_id, turno_id, dia_semana, es_descanso)
    SELECT v_e, t.id, d, NOT (d = ANY (t.laborables))
    FROM (VALUES (T_MAT, ARRAY[1,2,3,4,5]), (T_VES, ARRAY[1,2,3,4,5,6]), (T_OFI, ARRAY[1,2,3,4,5]),
                 (T_NOC, ARRAY[1,2,3,4,5]), (T_VCO, ARRAY[1,2,3,4,5,6,7])) AS t(id, laborables),
         generate_series(1, 7) d;

    -- Rol rotativo por días: Matutino ×4, Viernes corto, descanso ×2 (inicia lunes 2 nov)
    INSERT INTO rol_rotativo (empresa_id, nombre, tipo) VALUES (v_e, 'Semana con viernes corto', 'DIAS')
    RETURNING rol_rotativo_id INTO ROL;
    INSERT INTO rol_paso (empresa_id, rol_rotativo_id, posicion, turno_id)
    VALUES (v_e, ROL, 0, T_MAT), (v_e, ROL, 1, T_MAT), (v_e, ROL, 2, T_MAT), (v_e, ROL, 3, T_MAT),
           (v_e, ROL, 4, T_VCO), (v_e, ROL, 5, NULL), (v_e, ROL, 6, NULL);
    INSERT INTO rol_grupo (empresa_id, rol_rotativo_id, nombre, fecha_inicio)
    VALUES (v_e, ROL, 'A', DATE '2026-11-02') RETURNING rol_grupo_id INTO GRP;

    INSERT INTO dia_festivo (empresa_id, fecha, descripcion)
    VALUES (v_e, DATE '2026-11-16', 'Revolución Mexicana (se recorre al lunes)');

    -- 20 empleados: números 2001-2020
    --  1-8 Matutino (Centro) · 9-12 Vespertino (Norte) · 13-15 Oficina (Centro)
    --  16-17 Nocturno (Norte) · 18-19 Rol viernes corto (Centro) · 20 Matutino, ingresa el 23 nov
    --  El 8 se da de baja el 4 dic.
    FOR i IN 1..20 LOOP
        v_suc  := CASE WHEN i BETWEEN 9 AND 12 OR i IN (16, 17) THEN S2 ELSE S1 END;
        v_area := CASE WHEN i BETWEEN 13 AND 15 THEN A_ADM WHEN i IN (16, 17) THEN A_ALM ELSE A_VEN END;
        v_pue  := CASE WHEN i BETWEEN 13 AND 15 THEN P_AUX WHEN i IN (16, 17) THEN P_ALM
                       WHEN i IN (1, 9) THEN P_SUP ELSE P_VEN END;
        v_ing  := CASE WHEN i = 20 THEN DATE '2026-11-23' ELSE DATE '2025-01-06' + (i * 17) END;
        v_baja := CASE WHEN i = 8 THEN DATE '2026-12-04' END;

        INSERT INTO empleado (empresa_id, numero_empleado, nombre, apellido_paterno, apellido_materno,
                              fecha_ingreso, fecha_baja, activo, sucursal_id, area_id, puesto_id,
                              pin_hash, metodo_checada, registro_patronal_id)
        VALUES (v_e, (2000 + i)::text, nombres[i], paternos[i], paternos[21 - i],
                v_ing, v_baja, v_baja IS NULL, v_suc, v_area, v_pue,
                H_PIN, CASE WHEN i % 3 = 0 THEN 'PIN' ELSE 'FACIAL' END, RP)
        RETURNING empleado_id INTO v_emp;

        IF i BETWEEN 18 AND 19 THEN
            INSERT INTO empleado_turno (empresa_id, empleado_id, rol_grupo_id, vigente_desde, creado_por)
            VALUES (v_e, v_emp, GRP, GREATEST(v_ing, DATE '2026-11-02'), U);
        ELSE
            INSERT INTO empleado_turno (empresa_id, empleado_id, turno_id, vigente_desde, creado_por)
            VALUES (v_e, v_emp, CASE WHEN i BETWEEN 9 AND 12 THEN T_VES WHEN i BETWEEN 13 AND 15 THEN T_OFI
                                   WHEN i IN (16, 17) THEN T_NOC ELSE T_MAT END,
                    GREATEST(v_ing, DATE '2026-10-01'), U);
        END IF;
    END LOOP;

    -- Jefes: el 1 es jefe de Ventas Centro; el 9 de Norte
    UPDATE area SET jefe_empleado_id = (SELECT empleado_id FROM empleado WHERE empresa_id = v_e AND numero_empleado = '2001')
     WHERE area_id = A_VEN;
    UPDATE empleado SET jefe_id = (SELECT empleado_id FROM empleado WHERE empresa_id = v_e AND numero_empleado = '2001')
     WHERE empresa_id = v_e AND numero_empleado IN ('2002','2003','2004','2005','2006','2007','2008','2018','2019','2020');
    UPDATE empleado SET jefe_id = (SELECT empleado_id FROM empleado WHERE empresa_id = v_e AND numero_empleado = '2009')
     WHERE empresa_id = v_e AND numero_empleado IN ('2010','2011','2012');
END $$;

-- 2) Incidencias ------------------------------------------------------------------------
INSERT INTO incidencia (empresa_id, empleado_id, tipo_incidencia_id, fecha_inicio, fecha_fin, dias_laborables,
                        folio, motivo, estado, solicitado_por, resuelto_por, resuelto_en)
SELECT e.empresa_id, e.empleado_id, ti.tipo_incidencia_id, v.ini, v.fin, v.dias, v.folio, v.motivo, v.estado,
       u.usuario_id, CASE WHEN v.estado IN ('APROBADA','RECHAZADA') THEN u.usuario_id END,
       CASE WHEN v.estado IN ('APROBADA','RECHAZADA') THEN v.ini - 3 END
FROM (VALUES
        ('2003', 'VACACIONES',        DATE '2026-11-23', DATE '2026-11-27', 5, NULL,       'Vacaciones de fin de año adelantadas', 'APROBADA'),
        ('2010', 'INCAPACIDAD',       DATE '2026-12-01', DATE '2026-12-03', 3, 'AB123456', 'Incapacidad por enfermedad general',   'APROBADA'),
        ('2005', 'PERMISO_SIN_GOCE',  DATE '2026-11-13', DATE '2026-11-13', 1, NULL,       'Trámite personal en otra ciudad',      'APROBADA'),
        ('2014', 'PERMISO_CON_GOCE',  DATE '2026-12-07', DATE '2026-12-07', 1, NULL,       'Fallecimiento de un familiar',         'APROBADA'),
        ('2006', 'FALTA_JUSTIFICADA', DATE '2026-11-19', DATE '2026-11-19', 1, NULL,       'Cita médica con comprobante',          'APROBADA'),
        ('2007', 'VACACIONES',        DATE '2026-12-10', DATE '2026-12-11', 2, NULL,       'Asuntos familiares (pendiente)',       'SOLICITADA'),
        ('2011', 'DIA_ECONOMICO',     DATE '2026-11-30', DATE '2026-11-30', 1, NULL,       'Día económico rechazado por carga',    'RECHAZADA')
     ) AS v(num, clave, ini, fin, dias, folio, motivo, estado)
JOIN empresa em ON em.clave = 'demo-reportes'
JOIN empleado e ON e.empresa_id = em.empresa_id AND e.numero_empleado = v.num
JOIN tipo_incidencia ti ON ti.empresa_id = em.empresa_id AND ti.clave = v.clave
JOIN usuario u ON u.empresa_id = em.empresa_id AND u.rol = 'ADMIN_RH';

-- 3) Checadas ---------------------------------------------------------------------------
-- Cada empleado tiene un "perfil" para que los reportes muestren de todo:
--   2001-2002 puntuales (2002 checa de más el 4 y 18 nov y el 9 dic) · 2003-2004 retardos · 2005-2006 horas extra · 2007 faltas
--   2008 baja el 4 dic · 2009 puntual · 2010-2011 olvidan la salida · 2012 sale temprano
--   2013-2015 comida checada (2015 se excede) · 2016-2017 nocturno · 2018-2019 rol · 2020 nuevo ingreso
-- Casos fijos: 2002 trabaja el domingo 29 nov (prima dominical); 2004 trabaja el festivo 16 nov.
SELECT setseed(0.2026);

CREATE TEMP TABLE semilla_checada (
    empleado_id bigint, sucursal_id bigint, dispositivo_id bigint, tipo text, metodo text, ts timestamptz
) ON COMMIT DROP;

DO $$
DECLARE
    v_e bigint := (SELECT empresa_id FROM empresa WHERE clave = 'demo-reportes');
    r record; f date; dow int; num int;
    ent time; sal time; cruza boolean; trabaja boolean; es_rol boolean;
    t_in timestamptz; t_out timestamptz; c_out timestamptz; c_in timestamptz; disp bigint;
    falta boolean; sin_salida boolean; paso int;
BEGIN
    FOR r IN SELECT e.empleado_id, e.numero_empleado::int AS num, e.sucursal_id, e.fecha_ingreso, e.fecha_baja,
                    e.metodo_checada, t.hora_entrada, t.hora_salida, t.cruza_medianoche, t.comida_modo,
                    et.rol_grupo_id IS NOT NULL AS es_rol
             FROM empleado e
             JOIN empleado_turno et ON et.empleado_id = e.empleado_id
             LEFT JOIN turno t ON t.turno_id = et.turno_id
             WHERE e.empresa_id = v_e
    LOOP
        disp := (SELECT dispositivo_id FROM dispositivo WHERE empresa_id = v_e AND sucursal_id = r.sucursal_id LIMIT 1);
        num := r.num;
        FOR f IN SELECT d::date FROM generate_series(DATE '2026-11-02', DATE '2026-12-13', interval '1 day') d LOOP
            CONTINUE WHEN f < r.fecha_ingreso OR (r.fecha_baja IS NOT NULL AND f > r.fecha_baja);
            dow := extract(isodow FROM f);

            -- Horario del día
            IF r.es_rol THEN
                paso := (f - DATE '2026-11-02') % 7;
                trabaja := paso < 5;
                ent := '09:00'; sal := CASE WHEN paso = 4 THEN '17:00'::time ELSE '18:00'::time END; cruza := false;
            ELSE
                ent := r.hora_entrada; sal := r.hora_salida; cruza := r.cruza_medianoche;
                trabaja := dow <= CASE WHEN num BETWEEN 2009 AND 2012 THEN 6 ELSE 5 END;
            END IF;

            -- Casos fijos
            IF num = 2002 AND f = DATE '2026-11-29' THEN trabaja := true; ent := '09:00'; sal := '15:00'; END IF;
            IF f = DATE '2026-11-16' AND num <> 2004 THEN trabaja := false; END IF;      -- festivo
            IF num = 2003 AND f BETWEEN DATE '2026-11-23' AND DATE '2026-11-27' THEN trabaja := false; END IF;
            IF num = 2010 AND f BETWEEN DATE '2026-12-01' AND DATE '2026-12-03' THEN trabaja := false; END IF;
            IF (num = 2005 AND f = DATE '2026-11-13') OR (num = 2014 AND f = DATE '2026-12-07')
               OR (num = 2006 AND f = DATE '2026-11-19') THEN trabaja := false; END IF;
            CONTINUE WHEN NOT trabaja;

            falta := random() < CASE WHEN num = 2007 THEN 0.18 ELSE 0.02 END;
            CONTINUE WHEN falta;
            sin_salida := random() < CASE WHEN num IN (2010, 2011) THEN 0.15 ELSE 0.01 END;

            -- Entrada
            t_in := (f + ent) AT TIME ZONE 'America/Mexico_City';
            t_in := t_in + make_interval(mins => CASE
                        WHEN num IN (2003, 2004) AND random() < 0.35 THEN 11 + floor(random() * 30)::int  -- retardo
                        WHEN random() < 0.10 THEN 3 + floor(random() * 7)::int                             -- dentro de tolerancia
                        ELSE -floor(random() * 12)::int END,
                                   secs => floor(random() * 59)::int);
            -- Salida
            t_out := ((f + CASE WHEN cruza THEN 1 ELSE 0 END) + sal) AT TIME ZONE 'America/Mexico_City';
            t_out := t_out + make_interval(mins => CASE
                        WHEN num IN (2005, 2006) AND random() < 0.55 THEN 45 + floor(random() * 150)::int  -- horas extra
                        WHEN num = 2012 AND random() < 0.30 THEN -(20 + floor(random() * 50)::int)          -- sale temprano
                        ELSE floor(random() * 12)::int END,
                                   secs => floor(random() * 59)::int);

            INSERT INTO semilla_checada VALUES (r.empleado_id, r.sucursal_id, disp, 'ENTRADA', r.metodo_checada, t_in);
            -- 2002 "¿ya checé?": vuelve a checar a los 5 y 9 min (como quedaba antes de la ventana de 10 min).
            IF num = 2002 AND f IN (DATE '2026-11-04', DATE '2026-11-18', DATE '2026-12-09') THEN
                INSERT INTO semilla_checada VALUES (r.empleado_id, r.sucursal_id, disp, 'SALIDA',  r.metodo_checada, t_in + interval '5 min');
                INSERT INTO semilla_checada VALUES (r.empleado_id, r.sucursal_id, disp, 'ENTRADA', r.metodo_checada, t_in + interval '9 min');
            END IF;

            IF r.comida_modo = 'CHECADA' THEN
                c_out := (f + time '13:30') AT TIME ZONE 'America/Mexico_City' + make_interval(mins => floor(random() * 25)::int);
                c_in  := c_out + make_interval(mins => CASE WHEN num = 2015 AND random() < 0.5
                                                            THEN 75 + floor(random() * 30)::int
                                                            ELSE 55 + floor(random() * 8)::int END);
                IF NOT (random() < 0.06) THEN   -- a veces no checan la comida
                    INSERT INTO semilla_checada VALUES (r.empleado_id, r.sucursal_id, disp, 'SALIDA',  r.metodo_checada, c_out);
                    INSERT INTO semilla_checada VALUES (r.empleado_id, r.sucursal_id, disp, 'ENTRADA', r.metodo_checada, c_in);
                END IF;
            END IF;

            IF NOT sin_salida THEN
                INSERT INTO semilla_checada VALUES (r.empleado_id, r.sucursal_id, disp, 'SALIDA', r.metodo_checada, t_out);
            END IF;
        END LOOP;
    END LOOP;
END $$;

-- Inserta en orden de tiempo armando la cadena de folios y hashes como el disparador.
DO $$
DECLARE
    v_e bigint := (SELECT empresa_id FROM empresa WHERE clave = 'demo-reportes');
    r record; v_folio bigint := 0; v_hash text := NULL; v_srv timestamptz; v_uuid uuid; v_nuevo text;
BEGIN
    FOR r IN SELECT * FROM semilla_checada ORDER BY ts LOOP
        v_folio := v_folio + 1;
        v_srv   := r.ts + make_interval(secs => 1 + floor(random() * 4)::int);
        v_uuid  := gen_random_uuid();
        v_nuevo := checada_hash(v_e, v_folio, r.empleado_id, r.tipo, r.metodo, r.ts, v_srv, r.dispositivo_id,
                                NULL, v_uuid, NULL, v_hash);
        INSERT INTO checada (empresa_id, empleado_id, sucursal_id, dispositivo_id, tipo, metodo, ts_checada,
                             ts_dispositivo, ts_servidor, score_rostro, offline_uuid, folio_num, hash_anterior, hash)
        VALUES (v_e, r.empleado_id, r.sucursal_id, r.dispositivo_id, r.tipo, r.metodo, r.ts,
                r.ts, v_srv, CASE WHEN r.metodo = 'FACIAL' THEN round((0.86 + random() * 0.12)::numeric, 4) END,
                v_uuid, v_folio, v_hash, v_nuevo);
        v_hash := v_nuevo;
    END LOOP;
    RAISE NOTICE 'Checadas cargadas: %', v_folio;
END $$;

COMMIT;

-- Resumen
SELECT 'empleados' AS que, count(*) FROM empleado WHERE empresa_id = (SELECT empresa_id FROM empresa WHERE clave = 'demo-reportes')
UNION ALL SELECT 'checadas', count(*) FROM checada WHERE empresa_id = (SELECT empresa_id FROM empresa WHERE clave = 'demo-reportes')
UNION ALL SELECT 'incidencias', count(*) FROM incidencia WHERE empresa_id = (SELECT empresa_id FROM empresa WHERE clave = 'demo-reportes');
