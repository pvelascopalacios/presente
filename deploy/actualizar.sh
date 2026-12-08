#!/usr/bin/env bash
# Pone en producción la última versión de GitHub:
#   1. baja el código (rama main)
#   2. carga los secretos de Parameter Store
#   3. compila las imágenes y reinicia solo lo que cambió
#   4. borra imágenes viejas para no llenar el disco
set -euo pipefail

cd "$(dirname "$0")"

if [[ ! -f .env.produccion ]]; then
  echo "ERROR: falta deploy/.env.produccion (cópialo de .env.produccion.example y llénalo)." >&2
  exit 1
fi

echo "==> Bajando código de GitHub"
git -C .. pull --ff-only

echo "==> Cargando secretos"
bash cargar-secretos.sh

echo "==> Compilando y reiniciando (la primera vez tarda 10-15 minutos)"
docker compose up -d --build

echo "==> Limpiando imágenes viejas"
docker image prune -f >/dev/null

echo "==> Listo"
docker compose ps
