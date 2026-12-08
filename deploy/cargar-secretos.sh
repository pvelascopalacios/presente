#!/usr/bin/env bash
# Lee los secretos de Parameter Store (/presente/...) y los deja en .env.secretos,
# un archivo que solo puede leer el usuario actual. Usa el rol del servidor: no pide llaves.
set -euo pipefail

cd "$(dirname "$0")"
REGION="${AWS_REGION:-us-east-2}"
DESTINO=".env.secretos"
TEMPORAL="$(mktemp)"
trap 'rm -f "$TEMPORAL"' EXIT
chmod 600 "$TEMPORAL"

aws ssm get-parameters-by-path \
  --region "$REGION" \
  --path /presente \
  --recursive \
  --with-decryption \
  --query 'Parameters[*].[Name,Value]' \
  --output text |
while IFS=$'\t' read -r nombre valor; do
  clave="${nombre##*/}"
  if [[ "$valor" == *"'"* ]]; then
    echo "ERROR: el valor de $nombre tiene una comilla simple ('). Cámbialo en Parameter Store." >&2
    exit 1
  fi
  # Entre comillas simples: Docker Compose no interpreta $ ni otros caracteres.
  printf "%s='%s'\n" "$clave" "$valor"
done > "$TEMPORAL"

faltan=()
for requerido in DB_OWNER_PASSWORD DB_APP_PASSWORD JWT_SECRET BIOMETRIA_KEY; do
  grep -q "^${requerido}=" "$TEMPORAL" || faltan+=("$requerido")
done
if (( ${#faltan[@]} > 0 )); then
  echo "ERROR: faltan en Parameter Store: ${faltan[*]} (deben llamarse /presente/NOMBRE)." >&2
  exit 1
fi

mv "$TEMPORAL" "$DESTINO"
chmod 600 "$DESTINO"
trap - EXIT
echo "Secretos cargados: $(cut -d= -f1 "$DESTINO" | tr '\n' ' ')"
