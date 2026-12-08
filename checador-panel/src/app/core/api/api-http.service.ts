import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom, map, Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { ApiResponse } from './api.models';

type Params = Record<string, string | number | boolean | null | undefined>;

/**
 * Envoltura de HttpClient: arma la URL, quita parámetros vacíos y desenvuelve ApiResponse.
 * get/post/put/patch devuelven solo `data`; las variantes *Raw devuelven la respuesta completa
 * (para mostrar `messages`). Los errores ya llegan como UiApiError.
 */
@Injectable({ providedIn: 'root' })
export class ApiHttpService {
  private readonly http = inject(HttpClient);
  private readonly base = environment.apiUrl;

  get<T>(url: string, params?: Params): Promise<T> {
    return this.data(this.http.get<ApiResponse<T>>(this.base + url, { params: this.params(params) }));
  }

  post<T>(url: string, body: unknown = {}, params?: Params): Promise<T> {
    return this.data(this.http.post<ApiResponse<T>>(this.base + url, body, { params: this.params(params) }));
  }

  put<T>(url: string, body: unknown = {}): Promise<T> {
    return this.data(this.http.put<ApiResponse<T>>(this.base + url, body));
  }

  patch<T>(url: string, body: unknown = {}): Promise<T> {
    return this.data(this.http.patch<ApiResponse<T>>(this.base + url, body));
  }

  getRaw<T>(url: string, params?: Params): Promise<ApiResponse<T>> {
    return firstValueFrom(this.http.get<ApiResponse<T>>(this.base + url, { params: this.params(params) }));
  }

  postRaw<T>(url: string, body: unknown = {}, params?: Params): Promise<ApiResponse<T>> {
    return firstValueFrom(this.http.post<ApiResponse<T>>(this.base + url, body, { params: this.params(params) }));
  }

  putRaw<T>(url: string, body: unknown = {}): Promise<ApiResponse<T>> {
    return firstValueFrom(this.http.put<ApiResponse<T>>(this.base + url, body));
  }

  patchRaw<T>(url: string, body: unknown = {}): Promise<ApiResponse<T>> {
    return firstValueFrom(this.http.patch<ApiResponse<T>>(this.base + url, body));
  }

  deleteRaw<T>(url: string): Promise<ApiResponse<T>> {
    return firstValueFrom(this.http.delete<ApiResponse<T>>(this.base + url));
  }

  /** Descarga un archivo (Excel o PDF) y lo guarda con el nombre que manda el servidor. */
  async descargar(url: string, params?: Params, nombrePorOmision = 'reporte'): Promise<void> {
    const resp = await firstValueFrom(
      this.http.get(this.base + url, { params: this.params(params), responseType: 'blob', observe: 'response' }),
    );
    const disposition = resp.headers.get('Content-Disposition') ?? '';
    const nombre = /filename\*=UTF-8''([^;]+)/i.exec(disposition)?.[1] ?? /filename="?([^";]+)"?/i.exec(disposition)?.[1];
    const enlace = document.createElement('a');
    enlace.href = URL.createObjectURL(resp.body as Blob);
    enlace.download = nombre ? decodeURIComponent(nombre) : nombrePorOmision;
    enlace.click();
    URL.revokeObjectURL(enlace.href);
  }

  /** Como descargar(), pero mandando un cuerpo JSON (reportes armados por el usuario). */
  async descargarPost(url: string, body: unknown, nombrePorOmision = 'reporte'): Promise<void> {
    const resp = await firstValueFrom(
      this.http.post(this.base + url, body, { responseType: 'blob', observe: 'response' }),
    );
    const disposition = resp.headers.get('Content-Disposition') ?? '';
    const nombre = /filename\*=UTF-8''([^;]+)/i.exec(disposition)?.[1] ?? /filename="?([^";]+)"?/i.exec(disposition)?.[1];
    const enlace = document.createElement('a');
    enlace.href = URL.createObjectURL(resp.body as Blob);
    enlace.download = nombre ? decodeURIComponent(nombre) : nombrePorOmision;
    enlace.click();
    setTimeout(() => URL.revokeObjectURL(enlace.href), 1000);
  }

  private data<T>(obs: Observable<ApiResponse<T>>): Promise<T> {
    return firstValueFrom(obs.pipe(map((r) => r.data as T)));
  }

  private params(p?: Params): HttpParams | undefined {
    if (!p) {
      return undefined;
    }
    let hp = new HttpParams();
    for (const [k, v] of Object.entries(p)) {
      if (v !== null && v !== undefined && v !== '') {
        hp = hp.set(k, String(v));
      }
    }
    return hp;
  }
}

/** Primer mensaje de una respuesta (para avisos de éxito). */
export function mensajeDe(r: ApiResponse<unknown>, porOmision = 'Listo.'): string {
  return r.messages?.[0] ?? porOmision;
}
