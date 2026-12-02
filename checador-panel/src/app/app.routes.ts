import { inject } from '@angular/core';
import { Routes } from '@angular/router';
import { AuthService } from './core/auth/auth.service';
import { cambioPasswordGuard, invitadoGuard, rolGuard, sesionGuard } from './core/auth/auth.guard';
import {
  consolaGuard,
  consolaInvitadoGuard,
  consolaPasswordGuard,
  consolaPermisoGuard,
} from './features/consola/nucleo/consola.guard';
import { contadorGuard, contadorInvitadoGuard } from './features/contador/nucleo/contador.guard';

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
      { path: '', pathMatch: 'full', redirectTo: () => (inject(AuthService).esContador() ? 'checadas' : 'en-vivo') },
      {
        path: 'en-vivo',
        title: 'Panel en vivo · Presente',
        canActivate: [rolGuard],
        data: SIN_CONTADOR,
        loadComponent: () => import('./features/en-vivo/en-vivo').then((m) => m.EnVivoPagina),
      },
      {
        path: 'checadas',
        title: 'Checadas · Presente',
        loadComponent: () => import('./features/checadas/checadas').then((m) => m.ChecadasPagina),
      },
      {
        path: 'jornadas',
        title: 'Jornadas y alertas · Presente',
        loadComponent: () => import('./features/jornadas/jornadas').then((m) => m.JornadasPagina),
      },
      {
        path: 'incidencias',
        title: 'Incidencias · Presente',
        loadComponent: () => import('./features/incidencias/incidencias').then((m) => m.IncidenciasPagina),
      },
      {
        path: 'reportes',
        title: 'Reportes · Presente',
        loadComponent: () => import('./features/reportes/reportes').then((m) => m.ReportesPagina),
      },
      {
        path: 'empleados',
        title: 'Empleados · Presente',
        canActivate: [rolGuard],
        data: RH,
        loadComponent: () => import('./features/empleados/empleados').then((m) => m.EmpleadosPagina),
      },
      {
        path: 'empleados/:id',
        title: 'Ficha del empleado · Presente',
        canActivate: [rolGuard],
        data: RH,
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
        canActivate: [rolGuard],
        data: RH,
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
