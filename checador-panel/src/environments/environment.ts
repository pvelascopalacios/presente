/** Producción: el panel y la API se sirven desde el mismo dominio (o cambia apiUrl). */
export const environment = {
  production: true,
  apiUrl: '',
  /** Cada empresa entra en https://<clave>.<dominioBase>; la consola en https://consola.<dominioBase>. */
  dominioBase: 'presentechecador.mx',
};
