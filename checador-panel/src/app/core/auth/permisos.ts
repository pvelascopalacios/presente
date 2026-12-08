/** Lo que puede hacer un usuario del panel que no es administrador (1:1 con Permiso del backend). */
export type Permiso =
  | 'CHECADAS_VER'
  | 'CHECADAS_PEDIR'
  | 'CHECADAS_CORREGIR'
  | 'CHECADAS_APROBAR'
  | 'INCIDENCIAS_VER'
  | 'INCIDENCIAS_REGISTRAR'
  | 'INCIDENCIAS_APROBAR'
  | 'ACLARACIONES_CONTESTAR'
  | 'EMPLEADOS_VER'
  | 'EMPLEADOS_EDITAR'
  | 'EMPLEADOS_BIOMETRIA'
  | 'EMPLEADOS_PORTAL'
  | 'REPORTES_VER'
  | 'REPORTES_MEDIDA'
  | 'TURNOS_ASIGNAR'
  | 'TABLETS_ADMIN'
  | 'ANALITICA';

export type Plantilla = 'JEFE_AREA' | 'SUPERVISOR' | 'CONSULTA' | 'PERSONALIZADO';
export type Alcance = 'TODO' | 'SUCURSALES' | 'AREAS';

export interface GrupoPermisos {
  titulo: string;
  permisos: { id: Permiso; texto: string; ayuda?: string }[];
}

/** Cómo se ven en el editor de usuarios, por módulo. */
export const GRUPOS_PERMISOS: GrupoPermisos[] = [
  {
    titulo: 'Checadas',
    permisos: [
      { id: 'CHECADAS_VER', texto: 'Ver checadas, jornadas y panel en vivo' },
      { id: 'CHECADAS_PEDIR', texto: 'Pedir corrección de hora', ayuda: 'Queda pendiente hasta que alguien la aprueba.' },
      { id: 'CHECADAS_CORREGIR', texto: 'Corregir hora directo', ayuda: 'Se aplica al momento; la checada original se conserva.' },
      { id: 'CHECADAS_APROBAR', texto: 'Aprobar correcciones' },
    ],
  },
  {
    titulo: 'Incidencias',
    permisos: [
      { id: 'INCIDENCIAS_VER', texto: 'Ver vacaciones y permisos' },
      { id: 'INCIDENCIAS_REGISTRAR', texto: 'Registrar a nombre del empleado' },
      { id: 'INCIDENCIAS_APROBAR', texto: 'Aprobar o rechazar', ayuda: 'Lo que registre queda aprobado al momento.' },
      { id: 'ACLARACIONES_CONTESTAR', texto: 'Contestar aclaraciones del portal' },
    ],
  },
  {
    titulo: 'Empleados',
    permisos: [
      { id: 'EMPLEADOS_VER', texto: 'Ver fichas' },
      { id: 'EMPLEADOS_EDITAR', texto: 'Dar de alta, editar y dar de baja' },
      { id: 'EMPLEADOS_BIOMETRIA', texto: 'Rostro, PIN y celular' },
      { id: 'EMPLEADOS_PORTAL', texto: 'Invitar al portal del empleado' },
    ],
  },
  {
    titulo: 'Reportes',
    permisos: [
      { id: 'REPORTES_VER', texto: 'Descargar reportes' },
      { id: 'REPORTES_MEDIDA', texto: 'Reporte a tu medida' },
      { id: 'ANALITICA', texto: 'Ver analítica', ayuda: 'Tendencias de retardos, faltas y horas extra de su gente.' },
    ],
  },
  {
    titulo: 'Turnos y tablets',
    permisos: [
      { id: 'TURNOS_ASIGNAR', texto: 'Asignar turnos' },
      { id: 'TABLETS_ADMIN', texto: 'Administrar tablets' },
    ],
  },
];

export const PLANTILLAS: { id: Plantilla; texto: string }[] = [
  { id: 'JEFE_AREA', texto: 'Jefe de área' },
  { id: 'SUPERVISOR', texto: 'Supervisor' },
  { id: 'CONSULTA', texto: 'Solo consulta' },
  { id: 'PERSONALIZADO', texto: 'Personalizado' },
];

/** Respaldo por si el servidor no contesta; el editor usa GET /api/usuarios/plantillas. */
export const PERMISOS_PLANTILLA: Record<Exclude<Plantilla, 'PERSONALIZADO'>, Permiso[]> = {
  JEFE_AREA: ['CHECADAS_VER', 'CHECADAS_PEDIR', 'INCIDENCIAS_VER', 'INCIDENCIAS_REGISTRAR', 'EMPLEADOS_VER', 'REPORTES_VER', 'ANALITICA'],
  SUPERVISOR: [
    'CHECADAS_VER', 'CHECADAS_PEDIR', 'CHECADAS_CORREGIR', 'INCIDENCIAS_VER', 'INCIDENCIAS_REGISTRAR', 'INCIDENCIAS_APROBAR',
    'ACLARACIONES_CONTESTAR', 'EMPLEADOS_VER', 'REPORTES_VER', 'TURNOS_ASIGNAR', 'ANALITICA',
  ],
  CONSULTA: ['CHECADAS_VER', 'INCIDENCIAS_VER', 'EMPLEADOS_VER', 'REPORTES_VER', 'REPORTES_MEDIDA', 'ANALITICA'],
};

/** Lo que necesita cada permiso para tener sentido (igual que Permiso.completar del backend). */
export const REQUIERE: Partial<Record<Permiso, Permiso>> = {
  CHECADAS_PEDIR: 'CHECADAS_VER',
  CHECADAS_CORREGIR: 'CHECADAS_VER',
  CHECADAS_APROBAR: 'CHECADAS_VER',
  ACLARACIONES_CONTESTAR: 'CHECADAS_VER',
  INCIDENCIAS_REGISTRAR: 'INCIDENCIAS_VER',
  INCIDENCIAS_APROBAR: 'INCIDENCIAS_VER',
  EMPLEADOS_EDITAR: 'EMPLEADOS_VER',
  EMPLEADOS_BIOMETRIA: 'EMPLEADOS_VER',
  EMPLEADOS_PORTAL: 'EMPLEADOS_VER',
  TURNOS_ASIGNAR: 'EMPLEADOS_VER',
  REPORTES_MEDIDA: 'REPORTES_VER',
};

/** El contador externo conserva su acceso de nómina por rol. */
export const PERMISOS_CONTADOR: Permiso[] = [
  'CHECADAS_VER', 'CHECADAS_CORREGIR', 'INCIDENCIAS_VER', 'REPORTES_VER', 'REPORTES_MEDIDA',
];

export function textoPlantilla(p: string | null | undefined): string {
  return PLANTILLAS.find((x) => x.id === p)?.texto ?? 'Jefe de área';
}
