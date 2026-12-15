#!/usr/bin/env bash
# Clases de lógica crítica (dinero, impuestos, permisos) sin ningún test que las nombre.
# Criterio: archivo en application/service, domain/service, domain/model, listener, security o calculator
# cuyo nombre contiene una palabra crítica, y cuyo nombre simple no aparece en src/test.
# Uso: bash criticas-sin-test.sh <ruta a SII-ERP-AI-BACK>
set -euo pipefail
cd "${1:-SII-ERP-AI-BACK}/src"
PAT='F29|F22|Idpc|IDPC|Rli|RLI|Tax|Iva|IVA|Vat|Payslip|Payroll|Severance|Previred|Lre|Fee|Retention|Dte|Caf|Folio|Invoice|Payment|Treasury|Cash|Ledger|Balance|Income|Depreciation|Accounting|Entry|Close|Inventory|Stock|Pos|Permission|Tenant|Security|Jwt|Auth|Token|Role|Membership|Certificate|Rcv|Reconcil|Partner|Bank'
find main/java -name '*.java' -path '*modules*' \
  \( -path '*application/service*' -o -path '*domain/service*' -o -path '*listener*' -o -path '*security*' -o -path '*scheduler*' -o -path '*/rest/*' -o -path '*/web/*' \) \
  ! -path '*/energy/*' ! -path '*/dto/*' | sort | while read -r f; do
  n=$(basename "$f" .java)
  echo "$n" | grep -qE "$PAT" || continue
  grep -qE '^\s*(public\s+)?(interface|record|enum)\b' "$f" && continue
  if ! grep -rqw "$n" test; then
    printf '%s\t%s\n' "$(wc -l < "$f")" "${f#main/java/com/casrusil/siierpai/modules/}"
  fi
done | sort -rn
