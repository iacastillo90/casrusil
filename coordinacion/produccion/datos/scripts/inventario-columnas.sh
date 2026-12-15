#!/usr/bin/env bash
# A2 (DAT) — Inventario de columnas con datos personales en las migraciones Flyway.
# Solo lectura. Uso, desde la raíz del repo:  bash coordinacion/produccion/datos/scripts/inventario-columnas.sh
# Busca columnas cuyo nombre sugiere un dato personal (RUT, nombre, email, teléfono, salud,
# sueldo, género, etc.) y muestra tabla y archivo:línea de la migración que la crea.
set -euo pipefail
MIG="SII-ERP-AI-BACK/src/main/resources/db/migration"
PATRON='\b(rut|[a-z_]*_rut|email|phone[a-z_]*|full_name|first_name|last_name|contact_name|client_name|receiver_name|issuer_name|cashier_name|signer_name|signer_rut|username|password[a-z_]*|gender|afp|health_[a-z_]*|isapre_[a-z_]*|family_loads|base_salary|net_salary|hire_date|license_plate|rfid_tag|account_number|assigned_user_id|commercial_address|certificate_data)\b'
awk -v pat="$PATRON" '
  FNR==1 { tabla="" }
  /CREATE TABLE/ { tabla=$0; sub(/.*CREATE TABLE (IF NOT EXISTS )?/,"",tabla); sub(/ *\(.*/,"",tabla) }
  /ALTER TABLE/ { tabla=$0; sub(/.*ALTER TABLE /,"",tabla); sub(/ .*/,"",tabla) }
  /^\);/ { }
  {
    linea=tolower($0)
    if (tabla!="" && match(linea, /^ *(add column if not exists )?[a-z_]+ /)) {
      col=linea; sub(/^ *(add column if not exists )?/,"",col); sub(/ .*/,"",col)
      if (col ~ "^(" substr(pat,3,length(pat)-4) ")$") printf "%-45s %-28s %s:%d\n", tabla, col, FILENAME, FNR
    }
  }' "$MIG"/*.sql | sort -u
echo
echo "Nota: public.users/roles/organizations los borra V13; embeddings la crea langchain4j (PgVectorConfig.java:46)."
