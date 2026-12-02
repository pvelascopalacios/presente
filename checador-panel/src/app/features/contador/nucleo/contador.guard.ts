import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { ContadorAuthService } from './contador-auth.service';

export const contadorGuard: CanActivateFn = () =>
  inject(ContadorAuthService).activa() ? true : inject(Router).parseUrl('/contador/entrar');

export const contadorInvitadoGuard: CanActivateFn = () => {
  const auth = inject(ContadorAuthService);
  // Con contraseña temporal se queda en la pantalla de entrada para cambiarla.
  return auth.activa() && !auth.debeCambiarPassword() ? inject(Router).parseUrl('/contador') : true;
};
