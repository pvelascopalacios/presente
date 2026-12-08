-- Permisos detallados por usuario del panel (los que no son administradores de RH).
--   plantilla:  JEFE_AREA, SUPERVISOR, CONSULTA o PERSONALIZADO (ADMINISTRADOR para ADMIN_RH).
--   permisos:   lo que puede hacer (nombres de mx.com.checador.domain.seguridad.Permiso).
--   alcance:    a quién ve. AREAS = la gente de las áreas que dirige su empleado (o que le reporta directo);
--               SUCURSALES = la gente de las sucursales de la lista; TODO = toda la empresa.
-- Un usuario nunca se ve a sí mismo en su alcance: no aprueba ni corrige lo suyo.

ALTER TABLE usuario
    ADD COLUMN plantilla  text,
    ADD COLUMN permisos   text[]   NOT NULL DEFAULT '{}',
    ADD COLUMN alcance    text     NOT NULL DEFAULT 'TODO',
    ADD COLUMN sucursales bigint[] NOT NULL DEFAULT '{}';

ALTER TABLE usuario
    ADD CONSTRAINT ck_usuario_alcance CHECK (alcance IN ('TODO', 'SUCURSALES', 'AREAS')),
    ADD CONSTRAINT ck_usuario_alcance_sucursales CHECK (alcance <> 'SUCURSALES' OR cardinality(sucursales) > 0),
    ADD CONSTRAINT ck_usuario_alcance_areas CHECK (alcance <> 'AREAS' OR empleado_id IS NOT NULL),
    ADD CONSTRAINT ck_usuario_plantilla CHECK (plantilla IS NULL
        OR plantilla IN ('ADMINISTRADOR', 'JEFE_AREA', 'SUPERVISOR', 'CONSULTA', 'PERSONALIZADO'));

-- Los jefes de área de hoy conservan lo que ya hacían, más ver fichas y bajar el reporte de asistencia.
UPDATE usuario
   SET plantilla = 'JEFE_AREA',
       permisos  = ARRAY['CHECADAS_VER', 'CHECADAS_PEDIR', 'INCIDENCIAS_VER', 'INCIDENCIAS_REGISTRAR',
                         'EMPLEADOS_VER', 'REPORTES_VER'],
       alcance   = 'AREAS'
 WHERE rol = 'JEFE_AREA' AND empleado_id IS NOT NULL;

UPDATE usuario
   SET plantilla = 'JEFE_AREA',
       permisos  = ARRAY['CHECADAS_VER', 'CHECADAS_PEDIR', 'INCIDENCIAS_VER', 'INCIDENCIAS_REGISTRAR',
                         'EMPLEADOS_VER', 'REPORTES_VER'],
       alcance   = 'SUCURSALES',
       sucursales = ARRAY(SELECT s.sucursal_id FROM sucursal s WHERE s.empresa_id = usuario.empresa_id)
 WHERE rol = 'JEFE_AREA' AND empleado_id IS NULL
   AND EXISTS (SELECT 1 FROM sucursal s WHERE s.empresa_id = usuario.empresa_id);

UPDATE usuario SET plantilla = 'ADMINISTRADOR' WHERE rol = 'ADMIN_RH';
