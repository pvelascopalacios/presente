# checador-api

Backend del checador de entradas y salidas (Spring Boot 3.3 · Java 21 · PostgreSQL 16).

## Arranque local (Windows con Docker Desktop)

1. Copia `.env.example` como `.env` y cambia las contraseñas.
2. Levanta todo (PostgreSQL, MinIO y la API):
   ```
   docker compose up -d --build
   ```
   Usa `--build` la primera vez y cada vez que cambies código; las demás veces basta
   `docker compose up -d`. La primera compilación tarda unos minutos (baja las dependencias).
   La primera vez, `docker/initdb/01-roles.sh` crea el rol `checador_app`.
   Si cambias las contraseñas después, borra el volumen: `docker compose down -v`.
3. Ver el arranque de la API: `docker compose logs -f api`.
4. Prueba: `GET http://localhost:8082/actuator/health` → `{"status":"UP"}`.

Para depurar la API desde el IDE o con `mvn spring-boot:run`, detén solo su contenedor
(`docker compose stop api`) para liberar el puerto 8082; la API local lee el `.env` sola.

Puertos: PostgreSQL en **5435** y la API en **8082** para no chocar con tus otros proyectos.

## Reglas del esquema

- **Dos roles.** `checador_owner` migra; `checador_app` es el de la app, sin `DELETE` en
  empresa, empleado, usuario ni empleado_turno, y solo `INSERT`/`SELECT` en `bitacora`.
- **Multiempresa con RLS.** Cada tabla filtra por `empresa_id = app_empresa_id()`.
  `TenantTransactionAspect` ejecuta `set_config('app.empresa_id', ?, true)` al entrar a cada
  método `@Transactional` de un `@Service`. Sin empresa fijada, la app no ve filas.
  Por eso **todo acceso a datos va dentro de un `@Service` transaccional**, nunca directo
  desde un controller.
- **Llaves foráneas compuestas** `(empresa_id, x_id)`: nada puede apuntar a otra empresa.
- **Sin traslapes de turno** por empleado (`EXCLUDE USING gist` sobre la vigencia).
- **Login antes de conocer la empresa:** función `auth_usuario_por_correo(correo)`
  (`SECURITY DEFINER`).
- **Parámetros LFT** 2026–2030 cargados en `lft_parametro`; el 1 de enero de cada año
  aplica la fila siguiente sin tocar código. Confirmar con el abogado del cliente.
- Las entidades mapean las llaves foráneas como `Long` (sin relaciones JPA) y las
  consultas se escriben como `nativeQuery`.

## Primer uso

1. Agrega `JWT_SECRET` a tu `.env` (mínimo 32 caracteres; ver `.env.example`).
2. Importa `postman/Checador-API.postman_collection.json` en Postman.
3. Corre en orden: **1. Setup → Primer arranque**, **2. Auth → Login**. El login guarda los tokens
   en la colección y el resto de las peticiones ya los usan.

## Fase 2: tablet de kiosco

1. Agrega al `.env` las variables `S3_*` (ver `.env.example`) y levanta MinIO: `docker compose up -d`.
   Consola de MinIO: http://localhost:9101 (usuario `S3_ACCESS_KEY`, contraseña `S3_SECRET_KEY`).
2. En Postman: **6. Registrar tablet** (guarda el código) → **7. Publicar versión 1.0** →
   **8. Vincular tablet** (guarda el token) → **Checar con PIN y foto** (elige un `.jpg` en la parte `foto`).
3. Revisa en **9.**: la checada aparece "por revisar" (todas las de PIN lo están) y la cadena íntegra.

## Fase 3: reconocimiento facial

1. Agrega `BIOMETRIA_KEY` al `.env` (32 bytes en Base64, ver `.env.example`). **No la cambies después**:
   las plantillas cifradas con una llave no se pueden leer con otra.
2. El empleado firma el acuerdo en la tablet eligiendo rostro (con consentimiento).
3. RH genera el código: `POST /api/empleados/{id}/rostro/codigo` → el empleado lo teclea en la tablet
   (Registrar mi rostro) y mueve la cabeza en círculo hasta llenar el anillo.
4. Umbrales en `checador.biometria.*` (`application.yml`): ajústalos con los datos de la prueba piloto.

La app de la tablet está en el repositorio `checador-kiosco`.

## Fase 4: jornada y alertas de la LFT

- Cada checada nueva, corrección aprobada o checada rechazada recalcula la jornada de ese día
  (después de guardar la checada; si el cálculo falla, la checada no se pierde).
- La jornada pertenece al día de la **entrada**, aunque la salida caiga al día siguiente (turnos nocturnos).
- Ordinarias = hasta la jornada del turno (sin comida). Lo que pase es **extra** si llega a
  `checador.jornada.extra-minima-min` (15 min). Las horas extra cuentan sin autorización del jefe.
- Descanso o festivo trabajado se reporta aparte (`minutosDescansoTrabajado`).
- Semana de lunes a domingo, con los límites de `lft_parametro` de esa semana: extra al doble hasta el tope
  (art. 66), al triple hasta el excedente (art. 68) y "fuera de ley" lo que pase de ambos.
- Cierre automático cada hora (`checador.jornada.cierre-cron`): recalcula los 2 días anteriores de todos,
  marca faltas y días sin salida.
- **La primera vez** (o después de cambiar turnos o festivos): `POST /api/jornadas/recalcular?desde=&hasta=`.

## Fase 5: incidencias y reportes

- Catálogo de incidencias por empresa (nace con vacaciones, permisos con y sin goce, incapacidad del IMSS
  con folio, falta justificada y día económico). RH puede agregar o desactivar tipos.
- **RH** registra incidencias ya aprobadas. Un **jefe de área** las solicita solo para su gente
  (jefe directo o jefe del área) y RH las aprueba o rechaza. Nada se borra: se rechaza o se cancela.
- Un día laborable cubierto por una incidencia aprobada queda como `INCIDENCIA` en lugar de `FALTA`.
- Vacaciones por antigüedad (art. 76 LFT, reforma 2023): 12, 14, 16, 18, 20 días los primeros 5 años y
  +2 cada 5 años después. No se aprueban más días de los disponibles. Para el saldo con el que arranca cada
  empleado usa `POST /api/empleados/{id}/vacaciones/ajustes`.
- Reportes descargables: asistencia (Excel), horas extra por semana al doble/triple (Excel) y el
  **registro electrónico de jornada** por empleado (PDF o Excel) con folios, huellas y estado de la cadena.

## Endpoints

| Grupo | Rutas | Rol |
| --- | --- | --- |
| Setup | `GET /api/setup/estado`, `POST /api/setup` (solo con la base vacía) | público |
| Auth | `POST /api/auth/login`, `/refresh`, `/logout`; `GET /api/auth/yo` | público / con token |
| Sucursales, áreas, puestos | `GET`, `POST`, `PUT /{id}`, `PATCH /{id}/estado` | leer: ADMIN_RH, JEFE_AREA · escribir: ADMIN_RH |
| Empleados | `GET ?q=&sucursalId=&activo=`, `GET /{id}`, `POST`, `PUT /{id}`, `POST /{id}/baja`, `POST /{id}/reactivar`, `PUT /{id}/pin` | ídem |
| Turnos | `GET`, `GET /{id}`, `POST`, `PUT /{id}`, `PATCH /{id}/estado` | ídem |
| Asignación | `GET` y `POST /api/empleados/{id}/turnos` | ídem |
| Festivos | `GET ?anio=`, `POST`, `POST /oficiales?anio=`, `DELETE /{id}` | ídem |
| Tablets | `GET /api/dispositivos`, `POST`, `POST /{id}/codigo`, `PATCH /{id}/estado` | ADMIN_RH |
| Checadas | `GET /api/checadas?fecha=&empleadoId=`, `GET /por-revisar`, `PUT /{id}/revision`, `GET /verificar-cadena` | ADMIN_RH (leer también JEFE_AREA) |
| Correcciones | `GET /api/correcciones?estado=`, `POST`, `PUT /{id}/resolver` | ADMIN_RH |
| Acuerdo | `GET /api/acuerdos`, `POST`, `GET /firmas?versionId=` | ADMIN_RH |
| Rostro | `GET /api/empleados/{id}/rostro`, `POST /codigo`, `POST /borrar` | ADMIN_RH |
| Jornada | `GET /api/jornadas?desde=&hasta=&empleadoId=`, `GET /semana?fecha=&empleadoId=`, `POST /recalcular?desde=&hasta=&empleadoId=` | leer: ADMIN_RH, JEFE_AREA · recalcular: ADMIN_RH |
| Alertas | `GET /api/alertas?estado=&desde=&hasta=`, `PUT /{id}/atender` | leer: ADMIN_RH, JEFE_AREA · atender: ADMIN_RH |
| Tablero | `GET /api/panel/en-vivo?sucursalId=` | ADMIN_RH, JEFE_AREA |
| Tipos de incidencia | `GET /api/tipos-incidencia`, `POST`, `PUT /{id}` | leer: ADMIN_RH, JEFE_AREA · escribir: ADMIN_RH |
| Incidencias | `GET /api/incidencias?estado=&desde=&hasta=&empleadoId=`, `GET /{id}`, `POST`, `PUT /{id}/resolver`, `POST /{id}/cancelar` | crear y cancelar: ADMIN_RH, JEFE_AREA · resolver: ADMIN_RH |
| Vacaciones | `GET /api/empleados/{id}/vacaciones`, `POST /{id}/vacaciones/ajustes` | leer: ADMIN_RH, JEFE_AREA · ajustar: ADMIN_RH |
| Reportes | `GET /api/reportes/asistencia?desde=&hasta=`, `/horas-extra?desde=&hasta=`, `/registro-jornada?empleadoId=&desde=&hasta=&formato=pdf\|xlsx` | asistencia: ADMIN_RH, JEFE_AREA · demás: ADMIN_RH |
| Kiosco | `POST /api/kiosco/vincular`; con `X-Dispositivo-Token`: `POST /heartbeat`, `GET /empleados/{numero}`, `POST /checadas` (multipart, PIN), `POST /checadas/rostro` (multipart), `GET /configuracion`, `GET /plantillas`, `POST /enrolamiento/verificar`, `POST /enrolamiento`, `GET /version`, `GET /acuerdo`, `POST /acuerdo/firmar` | tablet |

## Sesión

- Token de acceso de 15 min y de renovación de 7 días. Cada `refresh` entrega un par nuevo y revoca el anterior.
- Si llega un token de renovación ya usado, se cierran todas las sesiones de ese usuario (posible robo).
- 5 contraseñas incorrectas bloquean la cuenta 15 minutos (`423 Locked`).
- Login, intentos fallidos, bloqueos y cierres de sesión quedan en `bitacora`.

## Reglas de negocio ya activas

- Alertas para RH: extra de la semana al 80 % del tope, tope rebasado, fuera de ley, más de 4 días con
  extra, más de 4 h extra en un día, más de 12 h en un día y salida sin registrar. Si una corrección hace
  que ya no aplique, pasa sola a `SIN_EFECTO`; atenderla pide una nota y queda en la bitácora.
- Un turno no puede pasar la jornada ordinaria semanal vigente (48 h en 2026). Si pasa la del siguiente
  año (46 h en 2027), se guarda pero la respuesta trae el aviso.
- Todo turno necesita al menos un día de descanso.
- Para cambiar de turno se asigna el nuevo con su fecha de inicio: el anterior se cierra solo un día antes.
- `POST /api/dias-festivos/oficiales?anio=2027` carga los descansos del art. 74 LFT (fr. I a VIII).

## Registro de checadas (art. 132 fr. XXXIV)

- `checada` solo admite inserciones. La base pone la hora del servidor, el folio (`CHK-000001`) y un hash
  SHA-256 que incluye el de la checada anterior. `GET /api/checadas/verificar-cadena` recalcula la cadena
  y señala el primer folio alterado o faltante.
- Entrada o salida se deduce sola: si la última fue entrada hace menos de 20 h, toca salida.
  Una segunda checada en menos de 2 minutos devuelve la anterior (doble toque).
- `offlineUuid` lo genera la tablet: reenviar la misma checada no la duplica. Con `sinConexion=true`
  cuenta la hora de la tablet (máximo 30 días atrás); en línea, la del servidor.
- Toda checada con PIN queda "por revisar" con su foto. RH la confirma o la rechaza con motivo
  (`checada_revision`, también inalterable).
- Correcciones: un alta aprobada inserta una checada nueva con método `CORRECCION`; una anulación
  aprobada deja la original y la marca como anulada. Nada se borra.
- 5 PIN incorrectos bloquean el PIN de ese empleado 5 minutos.

## Datos biométricos

- La plantilla es un vector de 192 números calculado en la tablet; no se guarda la foto del alta.
- Se guarda cifrada con AES-256-GCM (`BIOMETRIA_KEY`), amarrada a su empresa, empleado y modelo.
- La base rechaza plantillas de un empleado sin consentimiento biométrico firmado
  (`SIN_CONSENTIMIENTO_BIOMETRICO`). Borrar el rostro elimina las plantillas y pasa al empleado a PIN.
- La tablet descarga las plantillas de su sucursal por HTTPS y las guarda cifradas con una llave del
  Keystore de Android.
- Checada por rostro: similitud ≥ `umbral-coincidencia` → automática; entre `umbral-dudoso` y ese valor →
  se registra "por revisar"; menor → se rechaza y la tablet pide PIN. Posible foto/pantalla → "por revisar".

## Consola de administración y varias empresas (V9)

La consola es para los dueños del sistema: dar de alta empresas, asignar plan, registrar pagos,
suspender y reactivar. Vive en el mismo panel de Angular, en `/consola`, con su propia sesión.

**Primer superadministrador.** En el `.env`:

```
CONSOLA_ADMIN_CORREO=tu-correo@ejemplo.com
CONSOLA_ADMIN_NOMBRE=Prudens
CONSOLA_ADMIN_PASSWORD=una-contrasena-de-12-o-mas
```

Al arrancar, si no hay ningún superadministrador, se crea con esos datos. Entra en
`http://localhost:4200/consola/entrar`, cambia la contraseña en "Mi cuenta" y borra esas líneas del `.env`.

**Cómo queda separada cada empresa.** Una sola base de datos; cada fila lleva `empresa_id` y RLS no deja ver
otra empresa. La consola no tiene empresa: lo que cruza empresas (listar, crear, suspender vencidas) usa
funciones `SECURITY DEFINER` de la V9, y lo que hace sobre una empresa fija esa empresa y pasa por RLS.
Un token de la consola no sirve en el panel de una empresa, ni uno del panel en la consola.

**Suspender.** Bloquea la entrada al panel y cierra las sesiones. Las tablets siguen checando y los
cierres de jornada siguen corriendo; no se borra nada. Cada mañana (06:30, hora de México) se suspenden solas
las empresas con el pago vencido más sus días de gracia (15 por omisión), salvo las que están en prueba o
tienen la suspensión automática apagada. Registrar el pago que las pone al corriente las reactiva.

**Precios.** En `application.yml`, `checador.planes` (sin IVA). Los pagos ya registrados no cambian.

**Subdominios.** Cada empresa entra en `https://<clave>.midominio.com`; la pantalla de entrar muestra su
nombre y solo acepta usuarios de esa empresa. En local no hay subdominios: abre
`http://localhost:4200/login?empresa=<clave>`.

Para producción:

1. DNS: un registro comodín `*.midominio.com` (y `consola.midominio.com`, que cae en el mismo) apuntando al servidor.
2. Certificado comodín de Let's Encrypt (requiere validación por DNS, p. ej. `certbot --dns-route53`).
3. Nginx sirve el mismo build de Angular para todos los subdominios y pasa `/api/` a Spring Boot:

```nginx
server {
    listen 443 ssl http2;
    server_name midominio.com *.midominio.com;
    ssl_certificate     /etc/letsencrypt/live/midominio.com/fullchain.pem;
    ssl_certificate_key /etc/letsencrypt/live/midominio.com/privkey.pem;

    root /var/www/checador-panel;
    location /api/ { proxy_pass http://127.0.0.1:8082; proxy_set_header Host $host;
                     proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for; }
    location / { try_files $uri $uri/ /index.html; }
}
```

4. En el `.env` de producción: `DOMINIO_BASE=midominio.com` y
   `CORS_ORIGENES=https://*.midominio.com` (si el panel y la API comparten dominio, CORS ni siquiera se usa).
5. En Angular, `environment.ts`: `dominioBase: 'midominio.com'`.

Endpoints nuevos: `POST /api/consola/auth/login`, `GET /api/consola/empresas`, `GET /api/consola/empresas/{id}`,
`POST /api/consola/empresas`, `PUT /api/consola/empresas/{id}/suscripcion`, `POST /api/consola/empresas/{id}/pagos`,
`POST /api/consola/empresas/{id}/suspender|reactivar|restablecer-rh`, y sin sesión `GET /api/publico/empresa?clave=`.

## Contadores externos (V10)

Un contador (o despacho) que lleva la contabilidad de varias empresas cliente tiene **una sola cuenta**
y entra a todas las que le asignen desde la consola.

**Alta.** Consola → Contadores → "+ Nuevo contador": nombre, correo y empresas. Se muestra una vez la
contraseña temporal; al entrar, el contador crea la suya (mínimo 10 caracteres). "Nueva contraseña" genera
otra temporal y lo desbloquea. Quitarle una empresa o desactivarlo cierra sus sesiones al momento.

**Dónde entra.** `https://contadores.midominio.com` (cae en el comodín; en local:
`http://localhost:4200/contador/entrar`). Ve "Mis clientes" con los números del día de cada empresa y la
descarga en lote: un `.zip` con una carpeta por empresa (concentrado para nómina, checadas, asistencia,
horas extra; hasta 93 días). Las empresas suspendidas se saltan y se explica en `LEEME.txt`.

**Dentro de una empresa.** Al elegirla recibe una sesión normal del panel con rol `CONTADOR` (un usuario
"sombra" en esa empresa, que no puede entrar por el login del panel). Puede:

- ver checadas, jornadas, incidencias y descargar todos los reportes;
- **corregir horas directo** (`POST /api/correcciones/directa`): la checada original nunca se toca; queda
  anulada y se da de alta la nueva con método `CORRECCION`, su nombre y el motivo. Hasta 62 días atrás.
- no puede dar de alta empleados, tablets, usuarios ni incidencias.

RH también corrige directo desde Checadas ("Corregir hora", "+ Agregar checada que faltó") y puede
**revertir** una corrección (`POST /api/checadas/{id}/revertir`): anula la checada corregida y vuelve a poner
la hora original como corrección nueva. Nada se borra; todo queda en la bitácora.

**Reportes nuevos** (RH y contador): `GET /api/reportes/concentrado-nomina` (un renglón por empleado; las horas
extra al doble y al triple son de las semanas que cierran dentro del periodo) y `GET /api/reportes/checadas`
(todas las checadas con su estado, quién corrigió y el motivo).

Endpoints del contador (token propio, sin empresa): `POST /api/contador/auth/login`, `POST /api/contador/auth/password`,
`GET /api/contador/empresas`, `POST /api/contador/empresas/{id}/entrar`, `GET /api/contador/exportar`.
Consola: `GET|POST /api/consola/contadores`, `PUT /api/consola/contadores/{id}`,
`POST /api/consola/contadores/{id}/restablecer`, `GET /api/consola/contadores/empresas`.

La clave `contadores` queda reservada: ninguna empresa la puede usar como subdominio.

## Etapa 1 de cumplimiento (V11)

- **Tipo de jornada** (art. 60 LFT): cada turno se clasifica solo por su horario en diurna (8 h), nocturna
  (7 h) o mixta (7.5 h; con 3.5 h nocturnas o más es nocturna). El tiempo extra empieza al pasar el máximo
  de su tipo o la jornada del turno, lo que sea menor. Si un turno ya existente pasa del máximo, solo se
  avisa en Turnos; no se cambia nada solo. Después de actualizar, recalcula las jornadas del periodo en
  curso desde Configuración para que los turnos nocturnos tomen el nuevo tope.
- **Domingos trabajados** (art. 71): columna en el concentrado para nómina y en asistencia, con la nota de la
  prima dominical del 25%.
- **Baja con reglas de conservación**: al dar de baja se borran al momento las plantillas del rostro; checadas
  y fotos se conservan hasta un año después (art. 804). Pasado ese plazo, RH puede **depurar fotos**
  (`POST /api/empleados/{id}/depurar-fotos`); las checadas nunca se borran.
- **Expediente de jornada** (`GET /api/reportes/expediente?empleadoId=`): PDF con todo lo de la persona desde
  su ingreso: checadas con folio y huella, jornadas, correcciones (quién pidió, quién resolvió y por qué) e
  incidencias.
- **Pruebas automáticas** en `src/test`: tipo de jornada, cálculo diario y resumen semanal (doble, triple,
  fuera de ley). Corre `mvn test`.

## Etapa 2 de cumplimiento (V12)

- **Aviso de privacidad integral** (Configuración → Aviso de privacidad): la empresa llena responsable,
  domicilio, correo ARCO y quién atiende; el resto sale de la plantilla (rostro como dato sensible, PIN como
  alternativa, fotos, conservación, transferencias, ARCO y revocación). Al publicar una versión, el acuerdo de
  registro vigente se vuelve a publicar con el aviso incluido y la tablet pide firmarlo (mismo flujo de
  siempre, sin cambios en la app). Página pública: `https://<clave>.midominio.com/aviso`
  (`GET /api/publico/aviso?clave=`), con QR para imprimir junto a la tablet.
  El panel usa la librería `qrcode`: `npm install qrcode @types/qrcode`.
- **Revocación del consentimiento** (ficha del empleado → "Retiró su consentimiento"): queda registrada con
  fecha y medio, se borra su rostro y pasa a PIN. `POST /api/privacidad/revocaciones`.
- **El trabajador se entera de las correcciones**: después de checar, la tablet le muestra las correcciones a su
  hora (desde la instalación de V12) y responde si está de acuerdo
  (`POST /api/kiosco/correcciones/{id}/enterado`, solo hasta 10 min después de checar en esa tablet).
  La respuesta no cambia la corrección. Los desacuerdos aparecen a RH en Checadas y en las insignias, y se
  aclaran una sola vez (`POST /api/correcciones/{id}/aclarar`). El estado sale en el detalle de la checada, en el
  Excel de checadas y en el expediente de jornada.
- La app de la tablet solo cambia en la pantalla de resultado (widget `aviso_correccion.dart`); con un servidor
  anterior o sin red se comporta igual que antes.
