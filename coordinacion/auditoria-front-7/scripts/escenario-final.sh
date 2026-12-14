#!/bin/bash
# Después de las mediciones y de las pruebas de fugas: reclasificación, activo fijo y /documents.
set -u
S=$(cd "$(dirname "$0")" && pwd); W=$1; cd "$W"; export DL_DIR=$W/dl
act() { echo "##### $*" | cut -c1-200; node act.mjs seed.json "$@" 2>&1 | grep -E "API (POST|PUT|PATCH|DELETE)|TOAST|DUMP|MAIN|DIALOG|STEP ERROR|DOWNLOAD" | cut -c1-2500; }
act ACCOUNTANT shots/40-reclasifica-4299 /accounting/reclassification '[{"dump":true,"tag":"antes"},{"clickSel":"tr:has-text(\"Ingreso sin tipo\") button"},{"wait":800},{"select":["#reclas-destino","4201"]},{"dump":true,"tag":"modal"},{"role":["button","Generar asiento"]},{"wait":2500}]'
act ACCOUNTANT shots/41-reclasifica-5299 /accounting/reclassification '[{"clickSel":"tr:has-text(\"Útiles de oficina\") button"},{"wait":800},{"select":["#reclas-destino","5298"]},{"role":["button","Generar asiento"]},{"wait":2500}]'
for p in /accounting/income /accounting/f29 /accounting/ledger; do act ACCOUNTANT shots/42$(echo $p|tr / -) $p '[{"wait":1500}]'; done
act ACCOUNTANT shots/43-cierre-tras-reclasificar /accounting/close '[{"role":["button","Auditar período"]},{"wait":4000}]'
act ACCOUNTANT shots/44-activo-fijo /accounting/assets '[{"role":["button","Nuevo activo"]},{"fillSel":["#activo-nombre","Notebook contabilidad"]},{"fillSel":["#activo-valor","900000"]},{"fillSel":["#activo-fecha","2026-12-05"]},{"role":["button","Registrar activo"]},{"wait":2500}]'
printf '%%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj 2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj 3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 200 200]>>endobj\ntrailer<</Root 1 0 R>>\n%%%%EOF\n' > contrato.pdf
act ACCOUNTANT shots/45-documentos /documents "[{\"role\":[\"button\",\"Subir documento\"]},{\"fillSel\":[\"#doc-title\",\"Contrato arriendo oficina\"]},{\"fillSel\":[\"#doc-type\",\"CONTRATO\"]},{\"upload\":[\"#doc-file\",\"$W/contrato.pdf\"]},{\"clickSel\":\"[role=dialog] button[type=submit]\"},{\"wait\":3000}]"
