# Scripts de la auditoría A5 (operación y rendimiento)

Todo corre contra una pila local propia con datos sintéticos. Orden:

| Paso | Script | Qué hace |
|---|---|---|
| 1 | `01-pila-local.sh <bootJar>` | Postgres 16 + pgvector (55550), Redis (6550), MinIO (6551) y backend perfil prod (8250). Claves generadas al vuelo. |
| 2 | `node 02-registrar-empresas.mjs http://127.0.0.1:8250 50 > empresas.json` | Registra 50 empresas y su ADMIN por la API real. |
| 3 | `psql ... -v grande=20000 -v total=100000 -f 03-datos-sinteticos.sql` | 100.017 facturas (2 líneas c/u), 130.269 asientos (360.555 líneas). La empresa 1 tiene 20.000. |
| 4 | `node 04-carga.mjs <base> empresas.json <idx> <reps> <conc> <timeout_s> [pid]` | p50/p95/máx por pantalla, RSS y heap. Ej.: típica `1 3 1 120`, grande `0 3 1 120`, concurrente `1,2,...,10 2 10 120`. |
| 5 | `python3 -I 05-sii-sin-respuesta.py 6552` + `java ClienteSiiSinTimeout.java 6552 90 [20]` | SII que acepta la conexión y no contesta; cliente con la configuración de `SiiDteStatusSoapClient`. |
| 6 | `psql -f 06-fk-sin-indice.sql` | Claves foráneas sin índice y tablas sin clave primaria. |
| 7 | `07-respaldo-restauracion.sh a5-pg a5 a5` | pg_dump/pg_restore cronometrados y conteos. |
| 8 | `psql -f 08-experimento-indices.sql` | Experimento (no migración): crea los 2 índices faltantes para medir su efecto. |
| 9 | `java -cp "<BOOT-INF/lib>/*" Migrar.java <jdbc> <u> <clave> <carpeta> [versión]` | Flyway desde cero o hasta una versión, para comparar esquemas con `pg_dump --schema-only`. |

`lib-sesion.mjs` hace el login real (cookie `access_token`). Los resultados están en `../resultados/`.
