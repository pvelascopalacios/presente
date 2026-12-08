# Despliegue de Presente en AWS

Todo corre en un solo servidor (EC2, Ubuntu, Arm) con Docker:

```
Internet ──► Caddy (80/443, HTTPS automático)
               ├─ /api/...  ──► API (Spring Boot, 8082, solo interna)
               └─ lo demás  ──► Panel (Angular)
API ──► RDS PostgreSQL · S3 (fotos) · Brevo (correo)
```

| Recurso | Nombre |
|---|---|
| Región | Ohio, `us-east-2` |
| Servidor | `presente-servidor` (t4g.medium), IP fija 18.226.174.40 |
| Base | `presente-db` (PostgreSQL 16), usuarios `checador_owner` y `checador_app` |
| Fotos | bucket `presente-fotos-mx` |
| Secretos | Parameter Store, `/presente/...` |
| DNS | Route 53, zona `presentechecador.mx` (`@` y `*` → IP fija) |
| Rol del servidor | `presente-servidor-role` |

## Archivos

| Archivo | Para qué |
|---|---|
| `docker-compose.yml` | Levanta la API y Caddy. |
| `Dockerfile.web` | Compila el panel y arma Caddy con el módulo de Route 53. |
| `Caddyfile` | HTTPS y reparto: `/api` a la API, lo demás al panel. |
| `.env.produccion.example` | Configuración no secreta. Se copia como `.env.produccion`. |
| `cargar-secretos.sh` | Baja los secretos de Parameter Store a `.env.secretos` (solo lectura para ti). |
| `actualizar.sh` | Baja el código, carga secretos, compila y reinicia. |

`.env.produccion` y `.env.secretos` **nunca** se suben a GitHub (están en `.gitignore`).

## Secretos en Parameter Store (SecureString, Standard)

| Nombre | Qué es |
|---|---|
| `/presente/DB_OWNER_PASSWORD` | Contraseña de `checador_owner` (Flyway) |
| `/presente/DB_APP_PASSWORD` | Contraseña de `checador_app` (la API) |
| `/presente/JWT_SECRET` | Firma de sesiones. Si se cambia, todos vuelven a iniciar sesión. |
| `/presente/BIOMETRIA_KEY` | Cifra las plantillas de rostro. **Nunca cambiarla ni perderla.** |
| `/presente/CONSOLA_ADMIN_PASSWORD` | Primer superadministrador. Bórrala después del primer ingreso. |
| `/presente/MAIL_PASSWORD` | Llave SMTP de Brevo (cuando esté lista). |

Ningún valor puede tener comilla simple (`'`).

## Primera instalación (una sola vez)

### 1. Permisos de AWS que necesita el servidor

**a) Metadatos con 2 saltos.** Los contenedores de Docker leen las credenciales del rol a través de un
"salto" extra. Sin esto, la API no puede subir fotos y Caddy no puede sacar el certificado.

EC2 → Instances → `presente-servidor` → Actions → Instance settings → **Modify instance metadata options** →
**Metadata response hop limit: 2** → Save.

**b) Permiso sobre Route 53** (para el certificado `*.presentechecador.mx`).
Route 53 → Hosted zones → `presentechecador.mx` → copia el **Hosted zone ID** (empieza con `Z`).
IAM → Roles → `presente-servidor-role` → Add permissions → Create inline policy → JSON
(cambia `ZONA_ID` por el tuyo) → nombre `presente-certificado-dns`:

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Sid": "ListarZonas",
      "Effect": "Allow",
      "Action": ["route53:ListHostedZones", "route53:ListHostedZonesByName", "route53:GetChange"],
      "Resource": "*"
    },
    {
      "Sid": "RegistroTemporalDelCertificado",
      "Effect": "Allow",
      "Action": ["route53:ChangeResourceRecordSets", "route53:ListResourceRecordSets"],
      "Resource": "arn:aws:route53:::hostedzone/ZONA_ID"
    }
  ]
}
```

### 2. Herramientas en el servidor

Entrar: EC2 → `presente-servidor` → Connect → **SSM Session Manager** → Connect. Luego:

```bash
sudo su - ubuntu
sudo snap install aws-cli --classic
aws ssm get-parameters-by-path --region us-east-2 --path /presente --query 'Parameters[*].Name'
```

El último comando debe listar los 5 nombres `/presente/...` (sin valores). Si dice `AccessDenied`,
revisa el permiso `LeerSecretos` del rol.

### 3. Bajar el código (repositorio privado)

Se usa una **llave de solo lectura** para este servidor (deploy key):

```bash
ssh-keygen -t ed25519 -N "" -f ~/.ssh/github_presente -C "presente-servidor"
cat ~/.ssh/github_presente.pub
```

Copia la línea que empieza con `ssh-ed25519`. En GitHub: repositorio → Settings → **Deploy keys** →
Add deploy key → título `presente-servidor`, pega la llave, **sin** marcar "Allow write access" → Add key.

```bash
printf 'Host github.com\n  IdentityFile ~/.ssh/github_presente\n  IdentitiesOnly yes\n' >> ~/.ssh/config
chmod 600 ~/.ssh/config
git clone git@github.com:pvelascopalacios/presente.git ~/presente
```

(La primera vez pregunta si confías en github.com: escribe `yes`.)

### 4. Configuración no secreta

```bash
cd ~/presente/deploy
cp .env.produccion.example .env.produccion
nano .env.produccion
```

Cambia las líneas que dicen `CAMBIA`: `ACME_EMAIL`, `DB_HOST` (endpoint de RDS) y `CONSOLA_ADMIN_CORREO`.
Guardar en nano: `Ctrl+O`, `Enter`, `Ctrl+X`.

### 5. Arrancar

```bash
bash actualizar.sh
```

La primera vez tarda 10–15 minutos (compila Java y Angular). Al terminar, revisa:

```bash
docker compose logs -f api     # debe decir "Started ChecadorApiApplication"
docker compose logs -f web     # debe decir "certificate obtained successfully"
```

`Ctrl+C` para dejar de ver los registros (no apaga nada).

Abre **https://consola.presentechecador.mx** y entra con `CONSOLA_ADMIN_CORREO` y la contraseña de
`/presente/CONSOLA_ADMIN_PASSWORD`. Luego cámbiala en la consola y borra ese parámetro.

## Actualizar a una versión nueva

1. En tu computadora: `git push` a `main`.
2. En el servidor:

```bash
sudo su - ubuntu
cd ~/presente/deploy && bash actualizar.sh
```

Las migraciones de la base (Flyway) corren solas al arrancar la API.

## Comandos útiles

| Para | Comando (en `~/presente/deploy`) |
|---|---|
| Ver qué está corriendo | `docker compose ps` |
| Ver registros de la API | `docker compose logs -f --tail 200 api` |
| Reiniciar solo la API | `docker compose restart api` |
| Apagar todo | `docker compose down` |
| Espacio en disco | `df -h /` |
| Memoria | `free -h` |

## Si algo falla

| Síntoma | Causa probable |
|---|---|
| `cargar-secretos.sh`: AccessDenied | Falta el permiso `LeerSecretos` del rol o el rol no está en el servidor. |
| API: "Connection refused/timeout" a la base | `DB_HOST` mal escrito o la regla del grupo `presente-bd`. |
| API: "password authentication failed" | El valor en Parameter Store no coincide con la contraseña del usuario. |
| Fotos no suben / Caddy sin certificado: "no EC2 IMDS role found" | Falta el hop limit 2 (paso 1a). |
| Caddy: AccessDenied en Route 53 | Falta la política `presente-certificado-dns` o el `ZONA_ID` está mal. |
| Página sin candado o no carga | DNS aún no propaga, o Caddy todavía obtiene el certificado (ver `logs web`). |
