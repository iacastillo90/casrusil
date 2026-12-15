#!/bin/bash
# A5 — respaldo lógico y restauración CRONOMETRADA de la base, con verificación de conteos.
# Uso: 07-respaldo-restauracion.sh <contenedor postgres> <usuario> <base origen>
# No es el plan de respaldo de producción (ver OPERACION.md, OPS-02): mide cuánto tarda
# pg_dump/pg_restore con el volumen sintético y comprueba que lo restaurado es idéntico.
set -euo pipefail
C=$1; U=$2; DB=$3; R=${DB}_restaurada
q() { docker exec "$C" psql -U "$U" -d "$1" -Atq -c "$2"; }
cuenta="select (select count(*) from invoicing.invoices)||'/'||(select count(*) from public.invoice_items)||'/'||(select count(*) from accounting.accounting_entries)||'/'||(select count(*) from accounting.accounting_entry_lines)||'/'||(select count(*) from sso.users)||'/'||(select version from public.flyway_schema_history order by installed_rank desc limit 1)"
echo "origen  : $(q "$DB" "$cuenta")  (facturas/líneas/asientos/líneas asiento/usuarios/versión Flyway)"
echo "tamaño  : $(q "$DB" "select pg_size_pretty(pg_database_size('$DB'))")"
t0=$(date +%s.%N)
docker exec "$C" pg_dump -U "$U" -d "$DB" -Fc -Z 6 -f /tmp/respaldo.dump
t1=$(date +%s.%N)
echo "respaldo: $(echo "$t1 - $t0" | bc) s, $(docker exec "$C" du -h /tmp/respaldo.dump | cut -f1)"
q postgres "drop database if exists $R" >/dev/null; q postgres "create database $R" >/dev/null
t2=$(date +%s.%N)
docker exec "$C" pg_restore -U "$U" -d "$R" -j 4 --no-owner /tmp/respaldo.dump
t3=$(date +%s.%N)
echo "restaura: $(echo "$t3 - $t2" | bc) s (pg_restore -j 4)"
echo "restaur.: $(q "$R" "$cuenta")"
a=$(docker exec "$C" pg_dump -U "$U" -d "$DB" --schema-only --no-owner | grep -v -e '^--' -e '^[\\]' | md5sum | cut -c1-12)
b=$(docker exec "$C" pg_dump -U "$U" -d "$R" --schema-only --no-owner | grep -v -e '^--' -e '^[\\]' | md5sum | cut -c1-12)
echo "esquema : origen $a · restaurada $b $([ "$a" = "$b" ] && echo IGUAL || echo DISTINTO)"
# pg_dump vuelve a escribir algunos CHECK con otra forma textual equivalente tras restaurar: mostrar el diff.
diff <(docker exec "$C" pg_dump -U "$U" -d "$DB" --schema-only --no-owner | grep -v -e '^--' -e '^[\\]') \
     <(docker exec "$C" pg_dump -U "$U" -d "$R" --schema-only --no-owner | grep -v -e '^--' -e '^[\\]') | grep '^[<>]' | cut -c1-160 || true
