/** Formato único de respuesta del backend (ApiResponse). */
export interface ApiResponse<T> {
  ok: boolean;
  messages?: string[];
  data?: T;
  errors?: Record<string, string>;
}

/** Error ya normalizado para la UI (lo arma ApiErrorInterceptor). */
export class UiApiError extends Error {
  constructor(
    public readonly status: number,
    message: string,
    public readonly fieldErrors: Record<string, string> = {},
  ) {
    super(message);
    this.name = 'UiApiError';
  }

  get sinConexion(): boolean {
    return this.status === 0;
  }
}
