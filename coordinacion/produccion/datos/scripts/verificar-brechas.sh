#!/usr/bin/env bash
# A2 (DAT) — Comprobaciones estáticas que respaldan los hallazgos DAT-xx de DATOS.md.
# Solo lectura, sin red ni base de datos. Uso, desde la raíz del repo:
#   bash coordinacion/produccion/datos/scripts/verificar-brechas.sh
# Cada bloque imprime la evidencia; "SIN COINCIDENCIAS" es la evidencia de una ausencia.
set -uo pipefail
J="SII-ERP-AI-BACK/src/main/java/com/casrusil/siierpai"
R="SII-ERP-AI-BACK/src/main/resources"
F="SII-ERP-AI-FRONT/src"
b() { echo; echo "=== $1"; }
g() { grep -rn "$@" || echo "SIN COINCIDENCIAS"; }

b "DAT-01 Datos de trabajadores que la herramienta de IA entrega al modelo (Gemini)"
g -E 'row.put\("(name|afp|health|baseSalary)"' "$J/modules/ai_assistant/application/tools/GetEmployeesSummaryTool.java"
b "DAT-01 Proveedor del modelo de chat y endpoint de documentos"
g -E 'GoogleAiGeminiChatModel|generativelanguage.googleapis.com' "$J"
b "DAT-01 Embeddings: modelo local (no sale del servidor)"
g -E 'AllMiniLmL6V2EmbeddingModel' "$J"
b "DAT-02 Endpoints DELETE sobre titulares (empleados, leads, socios, honorarios, DMS, conocimiento)"
g -E '@DeleteMapping' "$J/modules/payroll" "$J/modules/crm" "$J/modules/partners" "$J/modules/fees" "$J/modules/dms" "$J/modules/ai_assistant"
b "DAT-02 Borrado en el vector store"
g -E 'embeddingStore\.remove' "$J"
b "DAT-03 Exportación de datos por titular (portabilidad)"
g -i -E 'portabilid|exportMyData|/me/export' "$J" "$F"
b "DAT-04 Registro de lecturas de datos personales (quién vio qué)"
g -i -E 'AccessLog|access_log|DataAccessAudit|personal_data_access' "$J" "$R"
b "DAT-05 Purga o retención programada"
g -i -E 'purge|retention_days|deleteOlderThan|anonymi[sz]|seudonim' "$J"
b "DAT-06 Datos personales en logs"
g -E 'log(ger)?\.(info|warn|error)\(.*\b(rut|to|recipientEmail|name)\b' "$J/modules/invoicing/infrastructure/adapter/in/rest/InvoiceImportController.java" "$J/shared/infrastructure/mail/EmailService.java" "$J/modules/sso/application/service/AuthService.java" "$J/modules/ai_assistant/application/scheduler/FinancialAdvisorScheduler.java"
b "DAT-08 Procedimiento o detección de brechas"
g -i -E 'incident|breach|vulneraci' "$J" SECURITY.md
b "DAT-09 Política de privacidad / términos en el front"
g -i -l -E 'pol[ií]tica de privacidad|privacy policy|t[eé]rminos (y condiciones|de servicio)' "$F"
b "DAT-10 TLS hacia la base de datos (sslmode) y MinIO"
g -E 'sslmode|ssl=true' "$R"
g -E '^minio.url' "$R"
b "DAT-11 Cifrado en la aplicación (solo certificado .p12 y su clave)"
g -E 'cipher\.(encrypt|encryptBytes)\(' "$J"
b "DAT-13 SMTP por defecto"
g -E '^spring.mail.host' "$R"
b "DAT-14 Briefing diario automático con datos financieros al modelo"
g -E '@Scheduled\(cron = "0 0 8' "$J/modules/ai_assistant/application/scheduler/FinancialAdvisorScheduler.java"
