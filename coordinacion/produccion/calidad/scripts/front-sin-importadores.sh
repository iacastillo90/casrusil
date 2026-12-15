#!/usr/bin/env bash
# Lista archivos .ts/.tsx de SII-ERP-AI-FRONT/src que ningún otro archivo importa (candidatos a código muerto).
# Excluye las rutas de Next (page, layout, route, middleware, loading, error, not-found) y los tests.
# Uso: bash front-sin-importadores.sh <ruta a SII-ERP-AI-FRONT>
set -euo pipefail
cd "${1:-SII-ERP-AI-FRONT}"
find src -type f \( -name '*.ts' -o -name '*.tsx' \) \
  ! -name '*.test.*' ! -name '*.d.ts' \
  ! -regex '.*/\(page\|layout\|route\|loading\|error\|not-found\|template\)\.tsx?' \
  ! -path 'src/middleware.ts' | sort | while read -r f; do
  rel=${f#src/}; noext=${rel%.*}; base=$(basename "$noext")
  [ "$base" = index ] && noext=$(dirname "$noext")
  # importado por alias @/..., por ruta relativa (nombre de archivo) o por import dinámico
  if ! grep -rqE "(@/${noext}|/${base})['\"]" src e2e 2>/dev/null --include='*.ts' --include='*.tsx' --exclude="$(basename "$f")"; then
    echo "$f"
  fi
done
