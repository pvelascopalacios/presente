# checador-panel

Panel web de RH del checador (Angular 20, componentes standalone + signals, SCSS, sin librerías de UI).

## Crear el proyecto (una sola vez)

```bash
npx @angular/cli@20 new checador-panel --style=scss --routing --ssr=false
cd checador-panel
npx ng generate environments
```

Después:

1. Borra `src/app/app.html` y `src/app/app.scss` (el componente raíz ya trae su plantilla).
2. Copia la carpeta `src/` de este zip encima de la del proyecto (reemplaza todo).
3. `npx ng serve` → http://localhost:4200

La API debe estar encendida en `http://localhost:8082` (se cambia en `src/environments/environment.development.ts`).
Para producción, `src/environments/environment.ts` usa el mismo dominio (`apiUrl: ''`).

## Entrega 1

- Login con renovación automática de sesión (token de acceso en memoria, de renovación en localStorage).
- Menú lateral con insignias de pendientes; en celular se vuelve menú desplegable.
- **Panel en vivo**: indicadores, ¿quién está?, extra de la semana contra el tope, alertas, pendientes y tablets.
  Se actualiza cada minuto.
- **Checadas**: lista por día y cola "por revisar", foto de evidencia, confirmar o rechazar, solicitar
  corrección (alta o anulación), aprobar o rechazar correcciones y verificar la cadena de huellas.
- El jefe de área ve el tablero y las checadas, sin acciones de RH.

Las demás pantallas (jornadas, incidencias, empleados, turnos, tablets, reportes, configuración) muestran
"siguiente entrega"; su diseño ya está aprobado.

## Estructura

```
src/app/
  core/api        ApiHttpService (desenvuelve ApiResponse), interceptor de errores → UiApiError
  core/auth       AuthService, interceptor de sesión (renueva con 401), guards
  core/data       PanelApi (todas las URLs), PendientesService (insignias)
  core/models     tipos 1:1 con los DTO del backend
  core/ui         avisos, formatos de fecha/hora, etiquetas de alertas
  layout/shell    menú lateral y avisos
  features/       login, en-vivo, checadas (+ diálogo de corrección), proximamente
```
