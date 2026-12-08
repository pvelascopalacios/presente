-- Analítica: permiso nuevo ANALITICA (tendencias de retardos, faltas y horas extra).
-- Los usuarios que siguen en una plantilla lo reciben, porque las tres plantillas ya lo incluyen.
-- Los PERSONALIZADO no cambian: RH decide si se los activa.

UPDATE usuario
   SET permisos = array_append(permisos, 'ANALITICA')
 WHERE plantilla IN ('JEFE_AREA', 'SUPERVISOR', 'CONSULTA')
   AND NOT ('ANALITICA' = ANY (permisos));

