import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { ConsolaAuthService } from './consola-auth.service';
import { PermisoConsola } from './consola.models';

export const consolaGuard: CanActivateFn = () =>
  inject(ConsolaAuthService).activa() ? true : inject(Router).parseUrl('/consola/entrar');

export const consolaInvitadoGuard: CanActivateFn = () =>
  inject(ConsolaAuthService).activa() ? inject(Router).parseUrl('/consola') : true;

/** Con contraseña temporal solo se puede entrar a Mi cuenta. */
export const consolaPasswordGuard: CanActivateFn = (_route, state) => {
  const auth = inject(ConsolaAuthService);
  return auth.debeCambiarPassword() && !state.url.startsWith('/consola/cuenta')
    ? inject(Router).parseUrl('/consola/cuenta')
    : true;
};

/** La página solo para quien tiene el permiso; si no, a Empresas (o a Mi cuenta si no ve empresas). */
export function consolaPermisoGuard(p: PermisoConsola): CanActivateFn {
  return () => {
    const auth = inject(ConsolaAuthService);
    if (auth.puede(p)) {
      return true;
    }
    return inject(Router).parseUrl(auth.puede('VER') ? '/consola/empresas' : '/consola/cuenta');
  };
}
