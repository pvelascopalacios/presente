import { Permiso } from './permisos';
import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { Rol } from './auth.models';
import { AuthService } from './auth.service';

/** Requiere sesión del panel (RH o jefe de área). */
export const sesionGuard: CanActivateFn = async () => {
  const auth = inject(AuthService);
  const router = inject(Router);
  if (!(await auth.asegurarSesion())) {
    return router.parseUrl('/login');
  }
  if (auth.rol() === 'EMPLEADO') {
    await auth.salir();
    return false;
  }
  // Con contraseña temporal solo puede ir a cambiarla.
  return auth.debeCambiarPassword() ? router.parseUrl('/cambiar-contrasena') : true;
};

/** Pantalla de cambio de contraseña: solo pide sesión (aunque sea con contraseña temporal). */
export const cambioPasswordGuard: CanActivateFn = async () => {
  const auth = inject(AuthService);
  return (await auth.asegurarSesion()) ? true : inject(Router).parseUrl('/login');
};

/** Requiere uno de los roles indicados en data.roles de la ruta. */
export const rolGuard: CanActivateFn = (route) => {
  const auth = inject(AuthService);
  const roles = (route.data?.['roles'] as Rol[] | undefined) ?? [];
  return roles.length === 0 || roles.includes(auth.rol() as Rol) ? true : inject(Router).parseUrl('/');
};

/** El login no se muestra a quien ya tiene sesión. */
export const invitadoGuard: CanActivateFn = async () => {
  const auth = inject(AuthService);
  return (await auth.asegurarSesion()) ? inject(Router).parseUrl('/') : true;
};

/**
 * Requiere el permiso de data.permiso (o alguno de la lista). Sin él, a su pantalla de inicio.
 * El administrador pasa siempre; el contador, con los de nómina.
 */
export const permisoGuard: CanActivateFn = (route) => {
  const auth = inject(AuthService);
  const pedido = route.data?.['permiso'] as Permiso | Permiso[] | undefined;
  const lista = pedido === undefined ? [] : Array.isArray(pedido) ? pedido : [pedido];
  if (lista.length === 0 || lista.some((p) => auth.puede(p))) {
    return true;
  }
  return inject(Router).parseUrl('/' + auth.inicio());
};
