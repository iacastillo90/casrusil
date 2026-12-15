#!/usr/bin/env bash
# Mide la cobertura de backend (JaCoCo por init script, sin tocar build.gradle) y front (Vitest v8, sin tocar
# package.json) y escribe las tablas por módulo. Requiere Docker (Testcontainers), JDK 21 y Node 22.
# Uso: bash medir-cobertura.sh <raíz del repo>
set -euo pipefail
ROOT=$(cd "${1:-.}" && pwd); S="$ROOT/coordinacion/produccion/calidad/scripts"
cd "$ROOT/SII-ERP-AI-BACK"
./gradlew test jacocoTestReport --init-script "$S/jacoco.init.gradle" --continue --console=plain
python3 -I "$S/cobertura-back-por-modulo.py" build/reports/jacoco/test/jacocoTestReport.csv
cd "$ROOT/SII-ERP-AI-FRONT"
npm ci --no-audit --no-fund
npm i --no-save --no-audit --no-fund "@vitest/coverage-v8@$(node -p "require('./node_modules/vitest/package.json').version")"
npx vitest run --coverage --coverage.provider=v8 --coverage.reporter=json-summary \
  --coverage.include='src/**' --coverage.reportsDirectory=/tmp/front-cov
python3 -I "$S/cobertura-front-por-carpeta.py" /tmp/front-cov/coverage-summary.json
