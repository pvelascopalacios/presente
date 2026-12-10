import { inject } from '@angular/core';
import { Router, Routes } from '@angular/router';
import { AuthService } from './core/auth/auth.service';
import { cambioPasswordGuard, invitadoGuard, permisoGuard, rolGuard, sesionGuard } from './core/auth/auth.guard';
import {
  consolaGuard,
  consolaInvitadoGuard,
  consolaPasswordGuard,
  consolaPermisoGuard,
} from './features/consola/nucleo/consola.guard';
import { contadorGuard, contadorInvitadoGuard } from './features/contador/nucleo/contador.guard';
import { portalGuard, portalInvitadoGuard } from './features/portal/portal.guards';

const RH = { roles: ['ADMIN_RH'] };
const SIN_CONTADOR = { roles: ['ADMIN_RH', 'JEFE_AREA'] };

export const routes: Routes = [
  // ---- Consola de administración (dueños del sistema): sesión aparte de la del panel ----
  {
    path: 'consola/entrar',
    canActivate: [consolaInvitadoGuard],
    title: 'Consola · Presente',
    loadComponent: () => import('./features/consola/entrar/consola-entrar').then((m) => m.ConsolaEntrar),
  },
  {
    path: 'consola',
    canActivate: [consolaGuard],
    canActivateChild: [consolaPasswordGuard],
    loadComponent: () => import('./features/consola/layout/consola-layout').then((m) => m.ConsolaLayout),
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'empresas' },
      {
        path: 'empresas',
        canActivate: [consolaPermisoGuard('VER')],
        title: 'Empresas · Consola',
        loadComponent: () => import('./features/consola/empresas/consola-empresas').then((m) => m.ConsolaEmpresas),
      },
      {
        path: 'empresas/nueva',
        canActivate: [consolaPermisoGuard('ALTA')],
        title: 'Nueva empresa · Consola',
        loadComponent: () => import('./features/consola/alta/consola-alta').then((m) => m.ConsolaAlta),
      },
      {
        path: 'solicitudes',
        canActivate: [consolaPermisoGuard('VER')],
        title: 'Solicitudes · Consola',
        loadComponent: () => import('./features/consola/solicitudes/consola-solicitudes').then((m) => m.ConsolaSolicitudes),
      },
      {
        path: 'contadores',
        canActivate: [consolaPermisoGuard('SOPORTE')],
        title: 'Contadores · Consola',
        loadComponent: () => import('./features/consola/contadores/consola-contadores').then((m) => m.ConsolaContadores),
      },
      {
        path: 'equipo',
        canActivate: [consolaPermisoGuard('EQUIPO')],
        title: 'Equipo · Consola',
        loadComponent: () => import('./features/consola/equipo/consola-equipo').then((m) => m.ConsolaEquipo),
      },
      {
        path: 'actividad',
        canActivate: [consolaPermisoGuard('EQUIPO')],
        title: 'Actividad · Consola',
        loadComponent: () => import('./features/consola/actividad/consola-actividad').then((m) => m.ConsolaActividad),
      },
      {
        path: 'cuenta',
        title: 'Mi cuenta · Consola',
        loadComponent: () => import('./features/consola/cuenta/consola-cuenta').then((m) => m.ConsolaCuenta),
      },
    ],
  },

  // ---- Aviso de privacidad público (sin sesión) ----
  {
    path: 'aviso',
    title: 'Aviso de privacidad',
    loadComponent: () => import('./features/aviso-publico/aviso-publico').then((m) => m.AvisoPublicoPage),
  },

  // ---- Baja de avisos por correo desde la liga del correo (sin sesión) ----
  {
    path: 'avisos/baja',
    title: 'Avisos por correo · Presente',
    loadComponent: () => import('./features/avisos/baja/baja-aviso').then((m) => m.BajaAvisoPagina),
  },

  // ---- Contadores externos: eligen empresa y entran al panel con rol CONTADOR ----
  {
    path: 'contador/entrar',
    canActivate: [contadorInvitadoGuard],
    title: 'Contadores · Presente',
    loadComponent: () => import('./features/contador/entrar/contador-entrar').then((m) => m.ContadorEntrar),
  },
  {
    path: 'contador',
    canActivate: [contadorGuard],
    title: 'Mis clientes · Presente',
    loadComponent: () => import('./features/contador/clientes/contador-clientes').then((m) => m.ContadorClientes),
  },

  // ---- Portal del empleado: su sesión va aparte de la del panel ----
  {
    path: 'mi/activar',
    title: 'Activa tu portal · Presente',
    loadComponent: () => import('./features/portal/activar/portal-activar').then((m) => m.PortalActivar),
  },
  {
    path: 'mi/entrar',
    canActivate: [portalInvitadoGuard],
    title: 'Mi portal · Presente',
    loadComponent: () => import('./features/portal/entrar/portal-entrar').then((m) => m.PortalEntrar),
  },
  {
    path: 'mi',
    canActivate: [portalGuard],
    loadComponent: () => import('./features/portal/layout/portal-layout').then((m) => m.PortalLayout),
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'inicio' },
      {
        path: 'inicio',
        title: 'Inicio · Mi portal',
        loadComponent: () => import('./features/portal/inicio/portal-inicio').then((m) => m.PortalInicio),
      },
      {
        path: 'dias',
        title: 'Mis días · Mi portal',
        loadComponent: () => import('./features/portal/dias/portal-dias').then((m) => m.PortalDias),
      },
      {
        path: 'vacaciones',
        title: 'Vacaciones · Mi portal',
        loadComponent: () => import('./features/portal/vacaciones/portal-vacaciones').then((m) => m.PortalVacaciones),
      },
      {
        path: 'solicitudes',
        title: 'Solicitudes · Mi portal',
        loadComponent: () => import('./features/portal/solicitudes/portal-solicitudes').then((m) => m.PortalSolicitudes),
      },
      {
        path: 'pedir',
        title: 'Pedir · Mi portal',
        loadComponent: () => import('./features/portal/pedir/portal-pedir').then((m) => m.PortalPedir),
      },
    ],
  },

  // ---- Panel de la empresa ----
  {
    path: 'login',
    canActivate: [invitadoGuard],
    title: 'Entrar · Presente',
    loadComponent: () => import('./features/login/login').then((m) => m.Login),
  },
  {
    path: 'cambiar-contrasena',
    canActivate: [cambioPasswordGuard],
    title: 'Cambiar contraseña · Presente',
    loadComponent: () => import('./features/cambiar-contrasena/cambiar-contrasena').then((m) => m.CambiarContrasena),
  },
  {
    path: '',
    canActivate: [sesionGuard],
    loadComponent: () => import('./layout/shell/shell').then((m) => m.Shell),
    children: [
      { path: '', pathMatch: 'full', redirectTo: () => inject(AuthService).inicio() },
      {
        path: 'sin-permisos',
        title: 'Presente',
        loadComponent: () => import('./features/sin-permisos/sin-permisos').then((m) => m.SinPermisosPagina),
      },
      {
        path: 'en-vivo',
        title: 'Panel en vivo · Presente',
        canActivate: [rolGuard, permisoGuard],
        data: { ...SIN_CONTADOR, permiso: 'CHECADAS_VER' },
        loadComponent: () => import('./features/en-vivo/en-vivo').then((m) => m.EnVivoPagina),
      },
      {
        path: 'primeros-pasos',
        title: 'Primeros pasos · Presente',
        canActivate: [rolGuard],
        data: RH,
        loadComponent: () => import('./features/primeros-pasos/primeros-pasos').then((m) => m.PrimerosPasosPagina),
      },
      {
        path: 'checadas',
        title: 'Checadas · Presente',
        canActivate: [permisoGuard],
        data: { permiso: 'CHECADAS_VER' },
        loadComponent: () => import('./features/checadas/checadas').then((m) => m.ChecadasPagina),
      },
      {
        path: 'jornadas',
        title: 'Jornadas y alertas · Presente',
        canActivate: [permisoGuard],
        data: { permiso: 'CHECADAS_VER' },
        loadComponent: () => import('./features/jornadas/jornadas').then((m) => m.JornadasPagina),
      },
      {
        path: 'incidencias',
        title: 'Incidencias · Presente',
        canActivate: [permisoGuard],
        data: { permiso: 'INCIDENCIAS_VER' },
        loadComponent: () => import('./features/incidencias/incidencias').then((m) => m.IncidenciasPagina),
      },
      {
        path: 'reportes/a-tu-medida',
        title: 'Reporte a tu medida · Presente',
        canActivate: [permisoGuard],
        data: { permiso: 'REPORTES_MEDIDA' },
        loadComponent: () => import('./features/reportes/medida/reporte-medida').then((m) => m.ReporteMedida),
      },
      {
        path: 'avisos',
        title: 'Mis avisos por correo · Presente',
        canActivate: [() => !inject(AuthService).esContador() || inject(Router).parseUrl('/')],
        loadComponent: () => import('./features/avisos/mis-avisos').then((m) => m.MisAvisosPagina),
      },
      {
        path: 'analitica',
        title: 'Analítica · Presente',
        canActivate: [permisoGuard],
        data: { permiso: 'ANALITICA' },
        loadComponent: () => import('./features/analitica/analitica').then((m) => m.AnaliticaPagina),
      },
      {
        path: 'reportes',
        title: 'Reportes · Presente',
        canActivate: [permisoGuard],
        data: { permiso: 'REPORTES_VER' },
        loadComponent: () => import('./features/reportes/reportes').then((m) => m.ReportesPagina),
      },
      {
        path: 'empleados',
        title: 'Empleados · Presente',
        canActivate: [permisoGuard],
        data: { permiso: 'EMPLEADOS_VER' },
        loadComponent: () => import('./features/empleados/empleados').then((m) => m.EmpleadosPagina),
      },
      {
        path: 'empleados/importar',
        title: 'Importar empleados · Presente',
        canActivate: [rolGuard],
        data: RH,
        loadComponent: () => import('./features/empleados/importar/importar-empleados').then((m) => m.ImportarEmpleados),
      },
      {
        path: 'empleados/:id',
        title: 'Ficha del empleado · Presente',
        canActivate: [permisoGuard],
        data: { permiso: 'EMPLEADOS_VER' },
        loadComponent: () => import('./features/empleados/ficha/ficha').then((m) => m.EmpleadoFicha),
      },
      {
        path: 'turnos',
        title: 'Turnos y festivos · Presente',
        canActivate: [rolGuard],
        data: RH,
        loadComponent: () => import('./features/turnos/turnos').then((m) => m.TurnosPagina),
      },
      {
        path: 'tablets',
        title: 'Tablets y celulares · Presente',
        canActivate: [permisoGuard],
        data: { permiso: 'TABLETS_ADMIN' },
        loadComponent: () => import('./features/tablets/tablets').then((m) => m.TabletsPagina),
      },
      {
        path: 'configuracion',
        title: 'Configuración · Presente',
        canActivate: [rolGuard],
        data: RH,
        loadComponent: () => import('./features/configuracion/configuracion').then((m) => m.ConfiguracionPagina),
      },
      {
        path: 'usuarios',
        title: 'Usuarios del panel · Presente',
        canActivate: [rolGuard],
        data: RH,
        loadComponent: () => import('./features/usuarios/usuarios').then((m) => m.UsuariosPagina),
      },
    ],
  },
  { path: '**', redirectTo: '' },
];
