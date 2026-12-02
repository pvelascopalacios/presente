/** Desarrollo: API local (CORS ya permite http://localhost:4200). */
export const environment = {
  production: false,
  apiUrl: 'http://localhost:8082',
  /**
   * En local no hay subdominios: para probar una empresa abre http://localhost:4200/login?empresa=<clave>
   * (se recuerda mientras la pestaña esté abierta).
   */
  dominioBase: '',
};
