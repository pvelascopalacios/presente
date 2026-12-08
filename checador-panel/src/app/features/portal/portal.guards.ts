import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { PortalService } from '../../core/portal/portal.service';

/** Páginas del portal: solo con sesión del empleado. */
export const portalGuard: CanActivateFn = () => {
  const portal = inject(PortalService);
  return portal.haySesion() ? true : inject(Router).parseUrl('/mi/entrar');
};

/** Entrar: si ya hay sesión, directo al inicio. */
export const portalInvitadoGuard: CanActivateFn = () => {
  const portal = inject(PortalService);
  return portal.haySesion() ? inject(Router).parseUrl('/mi') : true;
};
