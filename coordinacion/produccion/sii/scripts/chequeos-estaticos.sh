#!/usr/bin/env bash
# A3 — Auditoría SII: chequeos estáticos (solo lectura, sin red). Cada línea es evidencia de un hallazgo de SII.md.
# Uso: coordinacion/produccion/sii/scripts/chequeos-estaticos.sh   (desde cualquier carpeta del repo)
set -u
ROOT="$(cd "$(dirname "$0")/../../../.." && pwd)"
M="$ROOT/SII-ERP-AI-BACK/src/main"
J="$M/java/com/casrusil/siierpai/modules"
hit() { printf '%-8s %s\n' "$1" "$2"; }
cuenta() { grep -rlE "$1" "$J" 2>/dev/null | wc -l | tr -d ' '; }

echo "== Piezas del proceso de certificación que existen en el código (0 = no existe) =="
for p in LibroCompraVenta EnvioLibro RespuestaDTE EnvioRecibos RecepcionEnvio ResultadoDTE \
         ingresarAceptacionReclamoDoc listarEventosHistDoc ConsumoFolios DscRcgGlobal DescuentoPct; do
  hit "$(cuenta "$p")" "archivos con '$p'"
done

echo; echo "== SII-08 Boletas: el envío responde 501 =="
grep -n "isBoleta()" "$J/integration_sii/domain/service/DteSenderService.java" | head -1

echo; echo "== SII-09 Un solo DTE por sobre (List.of de un documento) =="
grep -n "List.of(new EnvioDteBuilder.SignedDte" "$J/integration_sii/domain/service/DteSenderService.java"

echo; echo "== SII-13 Resolución SII global (no por empresa) =="
grep -rn 'sii.resolucion' "$J" | sed "s|$ROOT/||"

echo; echo "== SII-15 Clave de ambiente: prod define sii.ambiente pero el código lee sii.environment =="
grep -n 'sii.ambiente\|sii.environment' "$M"/resources/application*.properties | sed "s|$ROOT/||"
hit "$(grep -rn 'sii.ambiente' "$J" | wc -l | tr -d ' ')" "usos de sii.ambiente en Java"
hit "$(grep -rn 'IDK' "$J" | grep -v '^\s*\*' | grep -v 'CafParser.java:3[67]' | wc -l | tr -d ' ')" "usos de IDK del CAF (ambiente del CAF) fuera de comentarios"

echo; echo "== SII-11 Vencimiento del CAF: se lee <FV>, que el CAF del SII no trae =="
grep -n '"FV"\|fechaVencimiento is null' "$J/integration_sii/infrastructure/parser/CafParser.java" \
  "$J/integration_sii/infrastructure/adapter/out/persistence/repository/CafJpaRepository.java" | sed "s|$ROOT/||"

echo; echo "== SII-03 RCV: cliente simulado =="
grep -n 'simulate\|getEstDteAv>' "$J/integration_sii/infrastructure/adapter/out/soap/SiiRcvSoapClient.java" | sed "s|$ROOT/||"

echo; echo "== SII-17 Representación impresa: copia CEDIBLE / acuse de recibo =="
hit "$(grep -ci 'cedible\|acuse de recibo' "$J/invoicing/infrastructure/pdf/InvoicePdfGenerator.java")" "menciones en InvoicePdfGenerator"

echo; echo "== SII-16 Intercambio: el correo al receptor adjunta solo el PDF =="
grep -n 'sendInvoiceEmail(' "$J/invoicing/domain/service/InvoiceDispatchService.java" | sed "s|$ROOT/||"

echo; echo "== PERF/SII-19 findActiveForFolio lee todos los CAF de todas las empresas =="
grep -n 'jpaRepo.findAll()' "$J/integration_sii/infrastructure/adapter/out/persistence/CafJpaAdapter.java" | sed "s|$ROOT/||"

echo; echo "== SII-20 Upload sin timeout =="
grep -n 'HttpClient.newBuilder()' "$J/integration_sii/infrastructure/adapter/out/rest/SiiUploadClient.java" | sed "s|$ROOT/||"
