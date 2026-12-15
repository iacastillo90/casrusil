#!/usr/bin/env bash
# Auditoría v8 A4: copia la prueba de reproducción al árbol de tests del backend,
# la ejecuta y la retira (la Fase A no modifica el código). Solo datos sintéticos;
# no levanta base de datos ni llama a servicios externos.
# Uso: coordinacion/produccion/tributario/scripts/correr-pruebas.sh
set -u
ROOT="$(cd "$(dirname "$0")/../../../.." && pwd)"
DEST="$ROOT/SII-ERP-AI-BACK/src/test/java/com/casrusil/siierpai/auditoria/v8"
mkdir -p "$DEST"
cp "$(dirname "$0")/AuditoriaV8TributarioTest.java" "$DEST/"
trap 'rm -rf "$ROOT/SII-ERP-AI-BACK/src/test/java/com/casrusil/siierpai/auditoria"' EXIT
cd "$ROOT/SII-ERP-AI-BACK"
./gradlew test --tests 'com.casrusil.siierpai.auditoria.v8.AuditoriaV8TributarioTest' --continue "$@"
status=$?
echo "Resultados: SII-ERP-AI-BACK/build/test-results/test/TEST-com.casrusil.siierpai.auditoria.v8.AuditoriaV8TributarioTest.xml"
exit $status
