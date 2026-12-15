#!/usr/bin/env bash
# A3 — Auditoría SII. Copia las pruebas de reproducción a src/test (temporalmente), las ejecuta y las retira.
# Las pruebas afirman el comportamiento CORRECTO: hoy fallan las que reproducen un hallazgo; deben quedar en
# verde cuando se corrija. Sin red, sin SII, sin credenciales: llaves y datos sintéticos.
# Uso: coordinacion/produccion/sii/scripts/run-a3-tests.sh   (desde la raíz del repo)
set -u
ROOT="$(cd "$(dirname "$0")/../../../.." && pwd)"
SRC="$ROOT/coordinacion/produccion/sii/scripts/tests"
BACK="$ROOT/SII-ERP-AI-BACK"
BASE="$BACK/src/test/java/com/casrusil/siierpai/modules/integration_sii"
declare -A DEST=(
  [A3AuthSeedRealFormatTest]=infrastructure/adapter/out/soap
  [A3QueryEstDteFechaTest]=infrastructure/adapter/out/soap
  [A3EstadoEnvioEprTest]=domain/service
  [A3ReferenciaSetTest]=domain/service
  [A3TedCaracteresTest]=infrastructure/xml
  [A3BoletaSinLineasTest]=infrastructure/xml
  [A3CafLlavesTest]=infrastructure/parser
)
COPIED=()
cleanup() { for f in "${COPIED[@]}"; do rm -f "$f"; done; }
trap cleanup EXIT
ARGS=()
for t in "${!DEST[@]}"; do
  cp "$SRC/$t.java" "$BASE/${DEST[$t]}/$t.java"; COPIED+=("$BASE/${DEST[$t]}/$t.java"); ARGS+=(--tests "*$t")
done
cd "$BACK" && ./gradlew test "${ARGS[@]}" --no-daemon --continue -q
STATUS=$?
echo "--- Resultado por prueba (build/test-results/test) ---"
for x in build/test-results/test/TEST-*A3*.xml; do
  python3 - "$x" <<'PY'
import sys, xml.etree.ElementTree as ET
r = ET.parse(sys.argv[1]).getroot()
for tc in r.iter('testcase'):
    bad = tc.find('failure') if tc.find('failure') is not None else tc.find('error')
    print(("ROJO " if bad is not None else "VERDE") + " " + r.get('name').split('.')[-1] + " > " + tc.get('name'))
    if bad is not None:
        print("      " + (bad.get('message') or '')[:300].replace('\n', ' '))
PY
done
exit $STATUS
