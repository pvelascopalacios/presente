#!/usr/bin/env bash
# Publica una versión nueva de la app para tablets.
#
#   ./publicar-apk.sh 1.0.1 3
#
# Antes: sube el APK a S3, en la carpeta descargas/ del bucket de fotos, con el nombre
#   presente-<versión>-<número>.apk      (ejemplo: presente-1.0.1-3.apk)
#
# El script:
#   1. baja el APK de S3 a deploy/descargas (con el rol del servidor; no usa llaves)
#   2. revisa que sea un APK y calcula su huella SHA-256
#   3. lo deja como la versión más nueva (presente.apk, el botón de /descargar)
#   4. anota versión, enlace y huella en .env.produccion (KIOSCO_*) y reinicia solo la API
# Las tablets ven la versión nueva en su siguiente revisión y comprueban la huella antes de instalar.
set -euo pipefail

cd "$(dirname "$0")"

VERSION="${1:-}"
CODIGO="${2:-}"
if [[ ! "$VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ || ! "$CODIGO" =~ ^[0-9]+$ ]]; then
  echo "Uso: ./publicar-apk.sh <versión> <número>     ejemplo: ./publicar-apk.sh 1.0.1 3" >&2
  echo "     (son los dos números de 'version: 1.0.1+3' en pubspec.yaml)" >&2
  exit 1
fi

ENV=.env.produccion
if [[ ! -f "$ENV" ]]; then
  echo "ERROR: falta deploy/$ENV" >&2
  exit 1
fi

# Lee una variable de .env.produccion (sin ejecutar el archivo).
leer() { grep -E "^$1=" "$ENV" | tail -n 1 | cut -d= -f2- | tr -d "'\"\r" || true; }

# Escribe o reemplaza una variable en .env.produccion.
poner() {
  if grep -qE "^$1=" "$ENV"; then
    sed -i "s|^$1=.*|$1=$2|" "$ENV"
  else
    printf '%s=%s\n' "$1" "$2" >> "$ENV"
  fi
}

DOMINIO="$(leer DOMINIO)"
BUCKET="$(leer S3_BUCKET)"
REGION="$(leer S3_REGION)"
if [[ -z "$DOMINIO" || -z "$BUCKET" || -z "$REGION" ]]; then
  echo "ERROR: faltan DOMINIO, S3_BUCKET o S3_REGION en $ENV" >&2
  exit 1
fi

ACTUAL="$(leer KIOSCO_VERSION_CODE)"
if [[ -n "$ACTUAL" && "$CODIGO" -le "$ACTUAL" ]]; then
  echo "ERROR: el número $CODIGO no es mayor que el publicado ($ACTUAL). Sube el número en pubspec.yaml y vuelve a compilar." >&2
  exit 1
fi

ARCHIVO="presente-${VERSION}-${CODIGO}.apk"
mkdir -p descargas
rm -f "descargas/${ARCHIVO}.tmp"

echo "==> Bajando s3://${BUCKET}/descargas/${ARCHIVO}"
# AWS CLI en un contenedor: usa el rol del servidor (metadatos con 2 saltos) y escribe como el usuario actual.
if ! docker run --rm \
      --user "$(id -u):$(id -g)" -e HOME=/tmp -e AWS_REGION="$REGION" \
      -v "$PWD/descargas:/salida" \
      amazon/aws-cli s3 cp "s3://${BUCKET}/descargas/${ARCHIVO}" "/salida/${ARCHIVO}.tmp" --only-show-errors; then
  echo "ERROR: no se pudo bajar el APK. Revisa que el nombre en S3 sea exactamente ${ARCHIVO}" >&2
  echo "       y que el rol del servidor pueda leer descargas/ (deploy/LEEME.md, 'Publicar la app')." >&2
  rm -f "descargas/${ARCHIVO}.tmp"
  exit 1
fi

# Un APK es un ZIP: empieza con "PK". Si no, es otro archivo o se bajó incompleto.
if [[ "$(head -c 2 "descargas/${ARCHIVO}.tmp")" != "PK" ]]; then
  echo "ERROR: el archivo bajado no es un APK." >&2
  rm -f "descargas/${ARCHIVO}.tmp"
  exit 1
fi
TAMANO="$(du -h "descargas/${ARCHIVO}.tmp" | cut -f1)"
HUELLA="$(sha256sum "descargas/${ARCHIVO}.tmp" | cut -d' ' -f1)"

mv "descargas/${ARCHIVO}.tmp" "descargas/${ARCHIVO}"
cp "descargas/${ARCHIVO}" "descargas/presente.apk.tmp"
mv "descargas/presente.apk.tmp" "descargas/presente.apk"
chmod 644 "descargas/${ARCHIVO}" "descargas/presente.apk"

echo "==> Anotando la versión en $ENV (respaldo en ${ENV}.bak)"
cp "$ENV" "${ENV}.bak"
poner KIOSCO_VERSION_CODE "$CODIGO"
poner KIOSCO_VERSION_NAME "$VERSION"
poner KIOSCO_APK_URL "https://${DOMINIO}/descargas/${ARCHIVO}"
poner KIOSCO_APK_SHA256 "$HUELLA"

echo "==> Reiniciando la API para que avise a las tablets"
docker compose up -d api

# Se guardan las 3 versiones más recientes (por si hay que regresar a una anterior).
ls -1t descargas/presente-*.apk 2>/dev/null | tail -n +4 | xargs -r rm -f

echo "==> Comprobando la descarga"
curl -s -o /dev/null -w "   %{http_code} https://${DOMINIO}/descargas/${ARCHIVO}\n" -I "https://${DOMINIO}/descargas/${ARCHIVO}" || true

echo
echo "Listo: Presente ${VERSION} (${CODIGO}), ${TAMANO}"
echo "  Descarga:  https://${DOMINIO}/descargar"
echo "  Huella:    ${HUELLA}"
