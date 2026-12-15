# A5 — Operación, infraestructura, rendimiento y resiliencia (auditoría v8, Fase A)

Hilo A5, rama `docs/audit-v8-operacion` desde `origin/integracion` @ `5ebb1b5`. 2026-12-15.
Solo lectura del código: no se corrigió nada. Las pruebas corrieron en una pila **local propia**
(contenedor del hilo, 4 CPU, 15 GB) con datos **sintéticos**. Scripts en
[`operacion/scripts/`](operacion/scripts/LEEME.md) y salidas crudas en [`operacion/resultados/`](operacion/resultados/).

## Resumen

| Severidad | Cantidad | Hallazgos |
|---|---|---|
| **P0** bloquea producción | 5 | OPS-01, OPS-02, PERF-01, OPS-03, OPS-04 |
| **P1** corregir antes de salir | 8 | PERF-02, PERF-03, OPS-05, OPS-06, OPS-07, OPS-08, OPS-09, OPS-10 |
| **P2** primeras semanas | 8 | OPS-11 a OPS-17, PERF-04 |
| **P3** mejora | 2 | OPS-18, PERF-05 |

Lo más grave, en una línea cada uno:

1. **El job que consulta el estado de los DTE enviados falla en cada corrida** (OPS-01). Ninguna factura emitida
   pasa de `ENVIADO` a `ACEPTADO`, y como la venta propia se contabiliza recién cuando el SII la acepta, **ninguna
   venta emitida llega a la contabilidad**.
2. **El cliente de autenticación del SII y el del RCV se crean con el constructor vacío** (OPS-02): la URL del SII
   queda en `null`. La renovación del token falla con `URI with undefined scheme` aunque la URL esté configurada.
3. **Con 20.000 facturas en una empresa, 9 de las 14 pantallas principales no responden en 120 s** (PERF-01).
   Con 1.633 facturas (empresa típica de la carga) tardan 11 a 42 s. Dos índices de claves foráneas explican la
   mayor parte: con ellos la empresa típica baja a 5 s como máximo, pero la grande sigue en 30 a 68 s (PERF-02).
4. **No hay respaldos automáticos ni restauración probada en un entorno real, ni monitoreo ni alertas** (OPS-03,
   OPS-04). Los dos son criterios del GO de la Fase E.

Lo que sí está bien y verificado: Flyway produce **el mismo esquema** desde cero y desde V16 o V24 (§5); un
respaldo lógico de la base de carga (219 MB) se hace en 3 s y se restaura en 1,2 s con conteos idénticos (§6);
la pila de producción ya exige cada secreto por variable y aísla Postgres, Redis y MinIO en una red interna (§1).

### Decisiones que son de Ivan

| # | Decisión | Por qué la necesito | Hallazgo |
|---|---|---|---|
| D-1 | Proveedor de hosting y región | Define base gestionada (con pgvector), respaldos, TLS, logs y costo. La región también la pide A2 (transferencias internacionales) | OPS-03, OPS-04 |
| D-2 | RPO y RTO aceptables | Fija cada cuánto se respalda y cuánto puede durar una caída. Propuesta: RPO 15 min, RTO 4 h | OPS-03 |
| D-3 | ¿Existe alguna base creada con `main`? | Las migraciones de `main` (V1 a V4) son otras; una base de `main` no se puede migrar a las de `integracion` | OPS-13 |
| D-4 | ¿Una o varias instancias del backend? | Con dos instancias, cada job programado corre dos veces (correos duplicados) | OPS-07 |
| D-5 | Almacenamiento S3: MinIO propio o gestionado | Ya está abierta en `docs/DESPLIEGUE.md` §7.2 | OPS-03 |

### Aviso sobre una llamada externa durante las pruebas

En las tres primeras corridas, el backend local llamó **4 veces** a `generativelanguage.googleapis.com` desde
`GET /reports/income-statement` (ver PERF-05), con la clave **sintética e inválida** `sintetica-no-valida`.
Gemini respondió `400 Bad Request`. No se envió ningún dato real (todo era sintético), pero la regla pide no
tocar sistemas de terceros: desde la cuarta corrida el JVM arrancó con un proxy HTTPS inexistente
(`01-pila-local.sh`) y no hubo más salidas. El SII nunca fue contactado: sus URL apuntaban a `127.0.0.1`.

---

## 1. Qué existe y qué falta para producción

| Ámbito | Qué existe hoy (evidencia) | Qué falta | Hallazgo |
|---|---|---|---|
| Hosting | `docker-compose.prod.yml` (5 servicios, red `backend` interna, solo el front publica en `127.0.0.1`) y checklist en `docs/DESPLIEGUE.md` §7 | Servidor o proveedor elegido; infraestructura como código; ningún entorno de producción existe | D-1 |
| Base de datos | Postgres 16 + pgvector en un contenedor con volumen local (`docker-compose.prod.yml:27-44`) | Base gestionada o réplica; respaldos; monitoreo de la base. 8 tablas sin clave primaria (PERF-04) | OPS-03 |
| Respaldos | Solo el ítem 19 del checklist: "Respaldo diario de Postgres (`pg_dump`) y del volumen de MinIO… probar una restauración" (`docs/DESPLIEGUE.md:253`) | Ningún script, cron ni destino fuera del servidor; ninguna restauración probada | OPS-03 |
| RPO / RTO | No están definidos en ningún archivo del repo (`grep -ri "RPO\|RTO"` sin resultados) | Definirlos (D-2) y probarlos | OPS-03 |
| Plan de recuperación ante desastres | No existe | Runbook: servidor nuevo + restaurar base y MinIO + reemitir secretos | OPS-03 |
| Monitoreo | Actuator `health,info,metrics` (`application.properties`); `metrics` solo para ADMIN | Exportador (no está `micrometer-registry-prometheus`; `/actuator/prometheus` → 404), tablero, monitoreo externo de disponibilidad | OPS-04 |
| Alertas | Ninguna | Alertas de caída, errores 5xx, latencia, disco, jobs fallidos, CAF por agotarse, respaldos | OPS-04 |
| Salud de servicios | `/actuator/health` con `db`, `redis`, `diskSpace`, `ssl`, `ping` (verificado como ADMIN) | MinIO, SII, correo y jobs no están; sin grupos `liveness`/`readiness` (404) | OPS-12 |
| Logs | Texto plano a stdout con `traceId` (formato por defecto de Spring Boot 3.4); sin `logback-spring.xml` | Logs JSON, centralización, retención, rotación del driver de Docker; quitar datos personales | OPS-09 |
| Trazas | `micrometer-tracing-bridge-otel` + exportador OTLP; `TRACING_SAMPLING_PROBABILITY=0.0` en el compose | Un colector OTLP y muestreo > 0 | OPS-04 |
| Secretos | Todos por variable, `${VAR:?}` en el compose; `.env.prod` con `chmod 600`; gitleaks en CI (`security-scan.yml`) | Gestor de secretos; rotación de `APP_CRYPTO_KEY` sin recargar certificados | OPS-15 |
| TLS y dominio | El compose espera un terminador TLS externo (`docker-compose.prod.yml:12-14`); checklist §7.1 pasos 2-3 | Configuración del proxy (nginx/Caddy) en el repo, renovación automática del certificado, HSTS (ver A1) | OPS-14 |
| CDN | No hay | Opcional: el front sirve `/_next/static` desde el contenedor. ❔ no medido | — |
| CI/CD | `ci.yml` (back, front, E2E en PR a `integracion`/`main`), `security-scan.yml` (gitleaks) | Despliegue continuo, registro de imágenes, escaneo de imágenes, prueba de migración desde la versión anterior, prueba de rendimiento | OPS-10 |
| Imágenes | Backend `eclipse-temurin:21-jre`, front `node:22-alpine` | Ambas corren como **root** (sin `USER` en `SII-ERP-AI-BACK/Dockerfile` ni en `SII-ERP-AI-FRONT/Dockerfile:19-34`) | OPS-10 |
| Recursos | `JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=75.0` (`docker-compose.prod.yml:102`) | Límites de memoria y CPU por servicio | OPS-11 |
| Jobs programados | 3 jobs con `@Scheduled` en un solo hilo | Locks entre instancias, timeouts, registro de ejecuciones, alertas | §4 |

---

## 2. Pruebas de carga

### Montaje

- Pila: Postgres 16 + pgvector (`pgvector/pgvector:pg16`, la imagen de producción) en `127.0.0.1:55550` con
  `pg_stat_statements`; Redis 7 en 6550; MinIO (`chainguard/minio`) en 6551; backend `bootJar` de `5ebb1b5`
  con **perfil `prod`** en 8250, `-Xmx1g`. Todo en el mismo contenedor de 4 CPU (el generador de carga también),
  así que los números absolutos son pesimistas; las proporciones son las que importan.
- Datos: 50 empresas registradas por la API real (`02-registrar-empresas.mjs`) y **100.017 facturas**
  (`03-datos-sinteticos.sql`): la empresa 1 tiene 20.000 y las otras 49 tienen 1.633 cada una. Cada factura
  tiene 2 líneas (200.034) y un asiento de 3 líneas; el 30 % tiene además un asiento de pago: 130.269 asientos y
  360.555 líneas. Fechas 2025-01-01 a 2026-12-14; 60 % ventas. Base: 219 MB.
- Medición: `04-carga.mjs` hace login real y pide cada pantalla hasta el último byte; reporta p50, p95 y
  máximo, más el RSS del proceso y el heap usado (actuator). Corte del cliente a 120 s.
- Pantallas: los endpoints que el front llama al abrir cada página (`SII-ERP-AI-FRONT/src/features/**/services`).

### Resultados (ms)

| Pantalla (endpoint) | Típica, base p50 / p95 | Grande, base | Típica + índices p50 / p95 | Grande + índices p50 / p95 | 10 usuarios + índices p50 / p95 |
|---|---|---|---|---|---|
| Panel: métricas (`/dashboard/finance/metrics`) | 37.802 / 48.935 | **> 120.000** | 2.913 / 3.687 | 33.618 / 34.159 | 7.321 / 7.818 |
| Panel: actividad (`/dashboard/recent-activity`) | 221 / 251 | 318 | 29 / 100 | 70 / 70 | 87 / 153 |
| Facturas (`/invoices`) | 15.130 / 17.962 | **> 120.000** | 237 / 342 | 2.750 / 2.988 | 827 / 918 |
| F29 del mes (`/accounting/f29?period=2026-11`) | 1.122 / 1.179 | 23.254 | 148 / 199 | 1.613 / 1.662 | 332 / 460 |
| Balance general (`/accounting/balance-sheet`) | 23.877 / 29.172 | **> 120.000** | 2.203 / 2.663 | 33.148 / 33.593 | 6.458 / 6.986 |
| Balance 8 columnas (`/accounting/balance-8-columns`) | 11.448 / 12.881 | **> 120.000** | 1.079 / 1.612 | 14.791 / 16.658 | 3.017 / 3.313 |
| Libro diario (`/accounting/entries`) | 23.957 / 24.108 | **> 120.000** | 2.570 / 2.664 | 30.721 / 34.228 | 6.158 / 6.751 |
| Libro mayor (`/accounting/ledger/110501`) | 30 / 34 | 145 | 34 / 51 | 67 / 79 | 61 / 90 |
| Cuentas corrientes (`/accounting/ledger/partners`) | 37.787 / 41.217 | **> 120.000** | 2.553 / 2.808 | 34.584 / 36.763 | 7.523 / 8.551 |
| Estado de resultados (`/reports/income-statement`) | 734 / 770 | 15.237 | 67 / 112 | 576 / 736 | 162 / 210 |
| Tesorería (`/treasury/ai-forecast?days=30`) | 40.109 / 40.281 | **> 120.000** | 2.777 / 2.824 | 34.216 / 34.540 | 7.091 / 7.524 |
| Cumplimiento (`/compliance/dashboard`) | 42.035 / 42.137 | **> 120.000** | 5.122 / 6.450 | **67.736 / 71.753** | **42.526 / 43.733** |
| Alertas F29 (`/compliance/f29/alerts`) | 10 / 11 | 19 | 14 / 16 | 9 / 13 | 20 / 39 |
| Escudo financiero (`/financial-shield/health`) | 38.085 / 38.766 | **> 120.000** | 2.988 / 3.055 | 33.814 / 34.099 | 7.030 / 7.327 |
| **RSS máx. / heap usado máx.** | 861 / 308 MiB | 1.187 / 584 MiB | 887 / 291 MiB | 1.176 / 534 MiB | 1.152 / 469 MiB |

n = 3 por pantalla en las corridas de una empresa, n = 1 en "Grande, base" (cada pantalla tarda o corta a
120 s) y n = 20 en la concurrente (10 usuarios de 10 empresas típicas, 2 vueltas). "Índices" es el
**experimento** `08-experimento-indices.sql` sobre la base local, no una migración. Salidas:
`resultados/carga-1` a `carga-5`.

Arranque del backend: 18,7 a 22,1 s (perfil prod, Flyway sin migraciones pendientes). RSS en reposo: 730 MiB.

### Consultas lentas (pg_stat_statements)

Primera medición, empresa típica, sin índices (3 pantallas abiertas):

| Llamadas | Total | Media | Consulta |
|---|---|---|---|
| 23.824 | 222,8 s | 9,35 ms | `select … from accounting.accounting_entry_lines where entry_id = $1` |
| 13.084 | 108,8 s | 8,32 ms | `select … from invoice_items where invoice_id = $1` |
| 39.981 | 6,1 s | 0,15 ms | `select … from accounting.accounts where company_id = $1 and code = $2` |

Con los índices, tras las 3 vueltas de la empresa grande:

| Llamadas | Total | Media | Consulta |
|---|---|---|---|
| 2.066.971 | **325,7 s** | 0,158 ms | `select … from accounting.accounts where company_id = $1 and code = $2` |
| 638.034 | 5,0 s | 0,008 ms | `accounting_entry_lines where entry_id = $1` |
| 389.454 | 3,3 s | 0,008 ms | `invoice_items where invoice_id = $1` |

Son tres N+1: uno por factura (líneas), uno por asiento (líneas) y uno **por línea de asiento** (nombre de la cuenta).

### Índices y claves faltantes (`06-fk-sin-indice.sql` sobre una base recién migrada)

- 13 claves foráneas sin índice. Las que pesan: `public.invoice_items(invoice_id)` y
  `accounting.accounting_entry_lines(entry_id)`. Las otras 11: `b2b.order_items(order_id)`,
  `ai_period_audit_issues(audit_log_id)`, `chargers(station_id)`, `connectors(charger_id)`,
  `crm_quote_lines(quote_id)`, `energy_measurements(session_id)`, `mrp_bom_items(bom_id)`,
  `partner_types(partner_id)`, `pos_transaction_items(pos_transaction_id)`,
  `purchase_order_lines(purchase_order_id)`, `wms_picking_items(task_id)`.
- `accounting.accounts` no tiene índice ni restricción única en `(company_id, code)`: solo la clave primaria.
- 8 tablas sin clave primaria: `accounting.accounting_entry_lines`, `accounting.f29_alerts`,
  `invoicing.invoice_audit_log`, `ai_period_audit_issues`, `mrp_bom_items`, `partner_types`,
  `treasury_cash_transactions`, `wms_picking_items`.
- La consulta de acuse de recibo (D4, V5-02) **ya está resuelta**: `/compliance/f29/alerts` responde en 9 a 39 ms
  incluso con 20.000 facturas y 10 usuarios. V5-01 (tesorería) **sigue abierta** y es parte de PERF-03.

---

## 3. Hallazgos

### OPS-01 · P0 · El job de estados DTE falla en cada corrida y ninguna venta emitida se contabiliza

- **Dónde:** `integration_sii/application/service/DteStatusService.java:79-91` (`refreshPending` sin transacción)
  → `InvoiceJpaAdapter.findByDteStatus` → `toDomain` recorre `InvoiceEntity.items`
  (`InvoiceEntity.java:105`, `@OneToMany` perezoso). Fuera de un request no hay sesión (open-in-view solo
  cubre requests HTTP).
- **Reproducir:** pila local, una factura con `dte_status='ENVIADO'` y `sii_track_id`, backend con
  `SII_STATUS_POLL_INITIAL_DELAY_MS=5000 SII_STATUS_POLL_INTERVAL_MS=10000`. Cada 10 s:
  ```
  WARN [scheduling-1] DteStatusScheduler : Falló la consulta periódica de estados del SII: failed to lazily
  initialize a collection of role: …InvoiceEntity.items: could not initialize proxy - no Session
  ```
  (`resultados/job-estados-dte.log`). `sii_status_attempts` queda en 0 en las 127 facturas `ENVIADO`.
- **Impacto:** es el único camino que pasa un DTE a `ACEPTADO`/`RECHAZADO` (no hay otro llamador de
  `DteStatusService`). La venta emitida se contabiliza al publicarse `InvoiceSiiAcceptedEvent`
  (`InvoiceAccountingListener.java:44-48`, decisión B-13): **ninguna venta emitida genera asiento**, el F29 y los
  estados financieros quedan sin esas ventas y el usuario no ve rechazos del SII. Solo queda un WARN en el log.
- **Por qué no lo vieron los tests:** `DteStatusServiceTest` usa `InvoiceRepository` simulado (`mock(...)`).
- **Arreglo:** leer las pendientes con una consulta transaccional de solo lectura que traiga lo necesario (o
  `@Transactional(readOnly = true)` en `refreshPending` con `join fetch`), y llamar a `refresh` por el proxy
  (ver OPS-08). Métrica y alerta de "DTE en ENVIADO hace más de N horas".
- **Prueba que lo demuestra:** test de integración con Testcontainers y Flyway: una factura `ENVIADO` con
  líneas, cliente SII simulado que responde `EPR`/`DOK`; `refreshPending()` debe dejarla `ACEPTADO` y crear su
  asiento.

### OPS-02 · P0 · Autenticación SII y RCV sin URL: Spring usa el constructor vacío

- **Dónde:** `integration_sii/infrastructure/adapter/out/soap/SiiAuthSoapClient.java:20-34` y
  `SiiRcvSoapClient.java:18-33`. Cada clase tiene tres constructores (el de `@Value`, uno `protected` vacío y
  uno para tests) y ninguno lleva `@Autowired`. Con varios constructores y ninguno marcado, Spring usa el
  constructor sin argumentos: `siiUrlAuth` y `httpClient` quedan en `null`. `SiiDteStatusSoapClient.java:44`
  sí lleva `@Autowired` y no tiene el problema.
- **Reproducir:** backend con `SII_URL_AUTH=http://127.0.0.1:6552/DTEWS` (verificado en `/proc/<pid>/environ`)
  y un certificado sintético (`keytool`, `01-pila-local.sh`) con `SII_CERTIFICATE_GLOBAL_FALLBACK=true`. Al
  minuto, `TokenRefreshScheduler`:
  ```
  Failed to refresh token for company …: Error getting seed from SII
  Caused by: java.lang.IllegalArgumentException: URI with undefined scheme   (SiiAuthSoapClient.java:48)
  ```
  El servidor de prueba en 6552 no recibió ninguna conexión (`resultados/job-token-sii.log`). La URL armada es
  `null + "/CrSeed.jws"`.
- **Impacto:** ni el job ni `POST /sii/sync` (`SiiIntegrationController.java:66`, mismo bean) pueden obtener el
  token del SII; el RCV queda igual (mismo patrón, verificado por lectura). Sin token no hay sincronización,
  auditoría espejo ni consulta de estados. Se cruza con A3.
- **Arreglo:** `@Autowired` en el constructor con `@Value` (o quitar el constructor vacío).
- **Prueba:** `@SpringBootTest` que obtiene el bean `SiiAuthSoapClient` y verifica contra un servidor HTTP
  simulado (WireMock o `HttpServer` del JDK) que `getSeed()` llega a la URL configurada. Lo mismo para el RCV.

### PERF-01 · P0 · Pantallas principales inutilizables con volumen real: N+1 sobre tablas sin índice

- **Dónde:** `InvoiceEntity.java:105` (líneas por factura, perezosas) y `AccountingEntryEntity.java:67`
  (`@ElementCollection(fetch = EAGER)` de líneas por asiento); en la base faltan los índices
  `invoice_items(invoice_id)` y `accounting_entry_lines(entry_id)` (§2). Cada factura o asiento leído hace una
  consulta que recorre toda la tabla.
- **Reproducir:** `01` a `04` de `scripts/`. Tabla de §2: empresa de 1.633 facturas, 7 de 14 pantallas entre
  11 y 42 s (p50); empresa de 20.000, 9 de 14 cortan a 120 s.
- **Impacto:** 20.000 facturas son unos dos años de una pyme con ~800 documentos al mes (RCV de compras y
  ventas). Panel, tesorería, balance, libro diario, cuentas corrientes, cumplimiento y escudo no cargan. Además
  cada request abandonado sigue ocupando la base (OPS-06).
- **Arreglo:** migración con los dos índices (más los otros 11 de §2) y quitar los N+1 (`join fetch`,
  `@BatchSize` o `hibernate.default_batch_fetch_size`, o proyecciones que no lean las líneas cuando no hacen
  falta). Los índices solos no bastan: ver PERF-02.
- **Prueba:** test de rendimiento con Testcontainers (como el de D4) que siembra 20.000 facturas y exige un
  tope por pantalla (propuesta: p95 < 2 s para una empresa de 20.000) y cuenta consultas por request
  (`hibernate.generate_statistics` o `pg_stat_statements`).

### OPS-03 · P0 · Sin respaldos automáticos, sin restauración probada y sin plan de recuperación

- **Dónde:** no hay script, cron ni servicio de respaldo en el repo (`grep -rIl "pg_dump\|pgbackrest\|wal-g\|restic"`
  solo encuentra `docs/DESPLIEGUE.md`). El volumen `postgres_data` y `minio_data` viven en el mismo servidor.
- **Medido aquí (`07-respaldo-restauracion.sh`):** base de 219 MB → `pg_dump -Fc` en **2,9 s** (31 MB),
  `pg_restore -j 4` en **1,2 s**; conteos de facturas, líneas, asientos, usuarios y versión Flyway (26) iguales.
  El esquema restaurado solo difiere en la forma textual de 3 `CHECK` equivalentes
  (`resultados/respaldo-restauracion.txt`). Esto prueba que el respaldo lógico funciona; **no** prueba un
  respaldo de producción.
- **Impacto:** si se pierde el disco del servidor se pierden contabilidad, certificados cifrados y documentos.
  El GO exige "restauración probada".
- **Arreglo propuesto (depende de D-1 y D-2):** base gestionada con PITR, o `pgBackRest`/`wal-g` con WAL
  continuo a un almacenamiento S3 en otra zona; respaldo diario de MinIO (`mc mirror`) al mismo destino;
  `APP_CRYPTO_KEY` guardada aparte (sin ella los certificados respaldados no sirven); restauración mensual
  automática en un entorno aislado; runbook de recuperación con RTO medido.
- **Prueba:** la restauración cronometrada de la Fase D sobre el respaldo real, con conteos y un login.

### OPS-04 · P0 · Sin monitoreo, métricas exportadas ni alertas

- **Dónde:** `build.gradle` no trae `micrometer-registry-prometheus` (`/actuator/prometheus` → 404 como
  ADMIN); `TRACING_SAMPLING_PROBABILITY=0.0` en el compose; ninguna configuración de alertas en el repo.
- **Impacto:** OPS-01 lleva fallando cada 30 min sin que nadie se entere: solo hay un `WARN`. Una caída, un
  disco lleno o el CAF agotado se descubren por el cliente. El GO exige "monitoreo activo".
- **Arreglo:** exportar métricas (Prometheus u OTLP), tablero con latencia y errores por endpoint, Hikari, JVM
  y jobs; monitoreo externo de `/actuator/health`; alertas a un canal (caída, 5xx, p95, disco, último respaldo,
  job sin éxito en 2 h, DTE en `ENVIADO` > 24 h, CAF por agotarse).
- **Prueba:** detener Postgres en staging y comprobar que llega la alerta en menos de 5 min.

### PERF-02 · P1 · Tercer N+1: una consulta por cada línea de asiento para el nombre de la cuenta

- **Dónde:** `accounting/infrastructure/persistence/AccountingEntryJpaAdapter.java:113-120`: `toDomain` llama
  `accountRepository.findByCode(company, code)` por cada línea. `accounting.accounts` no tiene índice en
  `(company_id, code)`.
- **Evidencia:** con los índices de PERF-01, 2.066.971 llamadas y 325,7 s de base en 3 vueltas de la empresa
  grande (§2). Por eso la empresa grande sigue en 30 a 68 s.
- **Arreglo:** cargar el plan de cuentas de la empresa una vez por request (un `Map` código → nombre) o un join;
  índice único `(company_id, code)` (también evita cuentas duplicadas).
- **Prueba:** el test de PERF-01 con un tope de consultas por request.

### PERF-03 · P1 · Endpoints que leen todo el historial de la empresa (o de todas)

- `GET /invoices` (`InvoiceController.java:132-136`) devuelve todas las facturas sin paginar: 1,57 MB para
  1.633 facturas; con 20.000 el front recibe ~19 MB. Lo mismo `GET /accounting/entries`.
- `OpenDocumentsService.java:46-51` (tesorería, panel, escudo e IA) lee **todos** los asientos y **todas** las
  facturas de la empresa en cada llamada (V5-01 de `DEUDA-TECNICA.md`, abierta).
- `InvoiceJpaAdapter.java:196-208` (`findByCompanyIdAndDateBetween`, usado por el auditor de cierre) hace
  `findAll()` de **todas las empresas** y filtra en Java. `CafJpaAdapter.java:71` (`findActiveForFolio`) igual.
- **Arreglo:** paginación en las listas; consultas filtradas por empresa, fecha y tipo de referencia en SQL.
- **Prueba:** test de integración con 2 empresas que verifica que la consulta lleva `company_id` y rango (plan
  con `Index Scan`) y que la lista pagina.

### OPS-05 · P1 · Llamadas al SII sin timeout de respuesta y un solo hilo para todos los jobs

- **Dónde:** `SiiDteStatusSoapClient.java:49` y `SiiAuthSoapClient.java:22` solo fijan `connectTimeout`; ningún
  `HttpRequest` lleva `.timeout(...)` (`SiiAuthSoapClient.java:47,82`, `SiiDteStatusSoapClient.java:111`,
  `SiiRcvSoapClient.java:60`). `SiiUploadClient.java:24` no fija ni el de conexión. No hay `TaskScheduler` ni
  `spring.task.scheduling.pool.size`: Spring Boot usa **un hilo** (`jstack` muestra solo `scheduling-1`).
- **Reproducir:** `python3 -I 05-sii-sin-respuesta.py 6552` (acepta y no contesta) y
  `java ClienteSiiSinTimeout.java 6552 90` (misma configuración que `SiiDteStatusSoapClient`):
  `SIN RESPUESTA tras 90 s: send() sigue bloqueado`. Con `.timeout(20 s)`: `HttpTimeoutException` a los 20,0 s.
- **Impacto:** si el SII acepta la conexión y se cuelga (pasa en cierres de mes), la llamada no vuelve nunca y,
  como los tres jobs comparten un hilo, se detienen también la renovación de tokens y el briefing diario hasta
  reiniciar. Lo mismo en un request de usuario: ocupa un hilo de Tomcat y una conexión indefinidamente.
- **Arreglo:** `.timeout()` en cada request al SII (30 a 60 s), `connectTimeout` en `SiiUploadClient`, pool de
  scheduling ≥ 3 y circuit breaker también en autenticación y consulta de estados.
- **Prueba:** test con un servidor que no responde: el job termina con error en el tiempo configurado y el
  siguiente job corre.

### OPS-06 · P1 · Los requests abandonados siguen consumiendo la base

- **Evidencia:** tras la corrida de la empresa grande (cliente corta a 120 s), `hikaricp.connections.active` = 6
  de 10 y 9 consultas activas en `pg_stat_activity` minutos después; al matar el backend, 8 consultas siguieron
  corriendo en Postgres hasta terminar solas.
- **Causa:** `spring.jpa.open-in-view` activo por omisión (el backend lo advierte al arrancar); sin
  `statement_timeout` ni timeout de transacción; pool de 10 conexiones por omisión.
- **Impacto:** unos pocos usuarios que recargan una pantalla lenta agotan el pool y bloquean a todas las empresas.
- **Arreglo:** `spring.jpa.open-in-view=false`, `statement_timeout` para el rol de la aplicación (p. ej. 30 s),
  timeout de transacción y tamaño de pool acorde a la base.
- **Prueba:** test que lanza una consulta más larga que el límite y verifica que se cancela y la conexión vuelve.

### OPS-07 · P1 · Jobs programados sin lock entre instancias

- **Dónde:** `TokenRefreshScheduler.java:53`, `DteStatusScheduler.java:31`, `FinancialAdvisorScheduler.java:49`;
  no hay ShedLock ni equivalente.
- **Impacto:** con dos instancias (o durante un despliegue sin corte) el briefing diario se envía dos veces a
  cada empresa y los tokens se renuevan dos veces. Impide escalar horizontalmente (D-4).
- **Arreglo:** ShedLock sobre Postgres (o una sola instancia de jobs por configuración).
- **Prueba:** dos contextos contra la misma base; el job corre una vez.

### OPS-08 · P1 · `DteStatusService.refresh` se llama por `this`: su `@Transactional` no aplica

- **Dónde:** `DteStatusService.java:83` llama `refresh(invoice)` dentro de la misma clase; el `@Transactional`
  de la línea 93 no pasa por el proxy. El intento se guarda (línea 104) **antes** de mirar si hay token, y el
  estado `ACEPTADO` se guarda (línea 139) antes de publicar el evento que crea el asiento.
- **Impacto (por lectura, no ejecutado porque OPS-01 corta antes):** si el asiento falla, la factura queda
  `ACEPTADO` sin asiento y no se vuelve a seleccionar; sin token vigente se gastan los 5 intentos sin consultar
  al SII (2,5 h con el intervalo de 30 min) y la factura queda en `ENVIADO` para siempre sin aviso. El
  comentario de la línea 36 dice que los intentos están "en memoria": hoy se guardan en `sii_status_attempts`.
- **Arreglo:** mover `refresh` a otro bean o usar `TransactionTemplate`; no contar intento sin token; job de
  reconciliación "aceptadas sin asiento".
- **Prueba:** test de integración donde el asiento lanza excepción: la factura sigue en `ENVIADO`.

### OPS-09 · P1 · Logs sin centralizar, sin rotación y con datos personales

- **Dónde:** `FinancialAdvisorScheduler.java:158` registra el correo del destinatario; `EmailService.java:35,46,72,86`
  el correo de cada destinatario con error; `InvoiceImportController.java:256-283` nombre y RUT de socios;
  `AuthService.java:60` el RUT de la empresa (que en una empresa individual es el de una persona). El compose no
  fija `logging:` (driver `json-file` sin rotación por omisión de Docker).
- **Impacto:** los logs crecen sin límite en el disco del servidor y contienen datos personales (cruce con A2).
- **Arreglo:** logs JSON, enmascarar correo y RUT, rotación (`max-size`, `max-file`) o envío a un servicio
  central con retención definida.
- **Prueba:** test que captura el log de esos métodos y verifica que no aparece el correo ni el RUT completos.

### OPS-10 · P1 · Imágenes como root y sin despliegue continuo ni escaneo de imágenes

- **Dónde:** `SII-ERP-AI-BACK/Dockerfile` y `SII-ERP-AI-FRONT/Dockerfile:19-34` sin `USER`; `backend-ci.yml` y
  `frontend-ci.yml` corren en `main`/`develop` y solo construyen `:latest`; no hay registro, firma ni escaneo
  (Trivy u otro); el despliegue es `git pull` + `up -d --build` en el servidor (`docs/DESPLIEGUE.md:257`).
- **Impacto:** un RCE en el backend tiene root en el contenedor; no hay forma de volver a la versión anterior
  sin recompilar; las imágenes no se revisan por CVE (A1 revisa dependencias).
- **Arreglo:** usuario sin privilegios; imágenes versionadas por commit en un registro; escaneo en CI;
  despliegue y rollback por etiqueta.
- **Prueba:** `docker run --rm <imagen> id -u` ≠ 0 en CI.

### OPS-11 · P2 · Memoria sin límites

- `MaxRAMPercentage=75` sin límite de memoria en el compose: el heap se calcula sobre la RAM del **servidor**.
  Medido con `-Xmx1g`: RSS en reposo 730 MiB, máximo 1.187 MiB, heap usado máximo 584 MiB (empresa grande).
- Propuesta: `mem_limit: 2g` para el backend (heap ~1,5 GB), 512 MiB para el front, y medir de nuevo tras PERF-01.

### OPS-12 · P2 · El health no cubre MinIO, SII, correo ni jobs, y Redis caído marca todo el backend

- `/actuator/health` (como ADMIN): `db`, `diskSpace`, `ping`, `redis`, `ssl`. Si Redis cae, el estado pasa a
  `DOWN` aunque solo login y logout dependen de él (`security.redis.fail-closed`); `/health/liveness` y
  `/health/readiness` responden 404.
- Arreglo: grupos de liveness y readiness; indicadores para MinIO y último éxito de cada job.

### OPS-13 · P2 · Las migraciones de `main` son otras (decisión D-3)

- `origin/main` trae `V1__add_metadata_to_entries.sql` a `V4__…`; `integracion` trae `V1__esquema_base.sql` a
  `V26`. Las de `main` **no corren sobre una base vacía** (`Migrar.java` sobre `/tmp/mig-main`:
  `ERROR: schema "accounting" does not exist`).
- Una base que haya corrido las de `main` tendrá en `flyway_schema_history` otro V1 a V4: al pasar a
  `integracion`, Flyway fallará la validación (deducido del mecanismo de checksums, ❔ no ejecutado porque no
  hay una base así). Si no existe ninguna base de `main` en uso, no hay impacto.

### OPS-14 · P2 · TLS, dominio y proxy no están en el repo

- El compose publica el front en `127.0.0.1` y delega TLS a un terminador "nginx, Caddy o balanceador"
  (`docs/DESPLIEGUE.md` §7.1 pasos 2-3), que no está versionado. Debe reemplazar `X-Forwarded-For` (lo usa el
  límite de login). Arreglo: configuración del proxy en el repo con renovación automática del certificado.

### OPS-15 · P2 · Secretos en un archivo del servidor y rotación costosa

- Todos llegan desde `.env.prod` (`chmod 600`). Rotar `APP_CRYPTO_KEY` obliga a que cada empresa vuelva a subir
  su certificado (`docs/DESPLIEGUE.md` §2). Arreglo: gestor de secretos del proveedor y claves versionadas
  (descifrar con la anterior y recifrar).

### OPS-16 · P2 · Una sola línea descuadrada tumba las pantallas de la empresa

- **Evidencia:** la primera siembra tenía asientos descuadrados por redondeo (error del script, corregido). Con
  ellos, las dos tarjetas del panel, F29, cuentas corrientes, estado de resultados y tesorería respondieron
  **400 "La solicitud tiene datos inválidos"** tras 20 a 34 s (`IllegalArgumentException: Accounting entry is not
  balanced` en `AccountingEntry.java:134`, al leer).
- **Impacto:** un asiento antiguo dañado (importación, edición directa) deja a la empresa sin sus pantallas, y el
  mensaje no dice cuál. Arreglo: validar al escribir y, al leer, marcar el asiento sin lanzar.

### OPS-17 · P2 · Briefing diario: destinatario de respaldo y empresas inactivas

- `FinancialAdvisorScheduler.java:55` procesa `findAll()` sin filtrar `isActive()` (el comentario dice "activas");
  si la empresa no tiene correo, envía su análisis a `spring.mail.username` (la cuenta del operador). Corre en el
  hilo único de jobs, una llamada a Gemini por empresa, en serie.

### PERF-04 · P2 · Tablas sin clave primaria

- Las 8 de §2. Varias herramientas de replicación lógica y de migración entre bases gestionadas exigen clave
  primaria. Arreglo: agregar `id` o una clave compuesta.

### OPS-18 · P3 · Jobs sin registro de ejecuciones

- Ningún job guarda cuándo corrió, cuánto tardó ni cuántos casos falló; solo logs. Arreglo: tabla o métrica
  por ejecución (lo pide OPS-04 para alertar).

### PERF-05 · P3 · El estado de resultados llama a Gemini en cada apertura

- `ReportingService.java:127` llama `aiAnalyst.generateExecutiveSummary` dentro de
  `GET /reports/income-statement`. Con la clave inválida respondió igual (sin resumen). ❔ no medido con una
  clave real (latencia y costo por apertura). Arreglo: generarlo a pedido o guardarlo por período.

---

## 4. Jobs programados

| Job | Frecuencia | Idempotencia | Reintentos | Si el SII no responde | Estado verificado |
|---|---|---|---|---|---|
| `DteStatusScheduler` (`DteStatusScheduler.java:31`) | 30 min (`SII_STATUS_POLL_INTERVAL_MS`) | Sí: solo toma `ENVIADO`; el asiento no se duplica (`existsBySourceDocument`, índice único parcial) | 5 por factura, guardados en `sii_status_attempts`; se gastan aunque no haya token | Se cuelga (OPS-05) | **Falla siempre** antes de llamar al SII (OPS-01) |
| `TokenRefreshScheduler` (`TokenRefreshScheduler.java:53`) | 55 min, fijo en código | Sí: omite tokens vigentes | No; espera la próxima vuelta | Se cuelga (OPS-05) | **Falla** con URL `null` (OPS-02) |
| `FinancialAdvisorScheduler` (`FinancialAdvisorScheduler.java:49`) | 08:00 todos los días (zona del contenedor, `TZ=America/Santiago`) | No: sin registro de envío; dos instancias envían dos veces (OPS-07) | No | No usa el SII; Gemini sin timeout propio ❔ | ❔ no ejecutado (cron fijo a las 8:00) |

Todos comparten el hilo `scheduling-1`.

## 5. Migraciones Flyway

Con `Migrar.java` (Flyway 10.20.1 del propio `bootJar`, misma configuración que `application.properties`) y
`pg_dump --schema-only` sin la tabla de historia:

| Base | Cómo se creó | Líneas del esquema | md5 |
|---|---|---|---|
| `fresh1`, `fresh2` | V1 → V26 desde cero | 1.404 | `51988592d852` |
| `desde_v16` | V1 → V16, luego V16 → V26 | 1.404 | `51988592d852` |
| `desde_v24` | V1 → V24 (estado de staging de D5), luego → V26 | 1.404 | `51988592d852` |
| `a5` | Migrada por el backend al arrancar | 1.404 | `51988592d852` |

Los cinco esquemas son idénticos. El backend arranca con `ddl-auto=validate` sobre ellos. La comparación con
`main` está en OPS-13.

## 6. Respaldo y restauración (medido)

Ver OPS-03 y `resultados/respaldo-restauracion.txt`. Con el crecimiento lineal medido (219 MB para 100.000
facturas), un `pg_dump` diario sigue siendo viable hasta varios millones de facturas; el límite real lo pone el
RPO: con un dump diario se pierde hasta un día, por eso la propuesta es WAL continuo o PITR gestionado.

## 7. Lo que no se pudo verificar

- ❔ Rendimiento del front (Next.js) y de la red: se midió el backend directo; el proxy same-origin del front
  agrega un salto. No es el cuello de botella con los tiempos actuales.
- ❔ Comportamiento con Redis caído bajo carga y con MinIO caído (por lectura: login y logout responden 503 por
  diseño; documentos fallan).
- ❔ El briefing diario (cron fijo a las 8:00) y la latencia real de Gemini.
- ❔ Construcción de imágenes con `docker compose build` (igual que en D5, sin salida a npm/Maven dentro de
  `docker build` en la nube).
- ❔ Cualquier cosa contra el SII real: por regla, nunca se contactó.

## 8. Orden sugerido para la Fase C (zona de código)

1. **integration_sii** (OPS-02, OPS-01, OPS-05, OPS-08): `@Autowired`, consulta transaccional, timeouts, pool de
   jobs. Cambios chicos y desbloquean la emisión real. Con test de integración.
2. **Migración de índices** (PERF-01, PERF-02 parte de base, PERF-04): una `V27` con los 13 índices y el único
   de `accounts`; renumerar si otra rama toma la V.
3. **Persistencia de invoicing y accounting** (PERF-01 N+1, PERF-02, PERF-03, OPS-06): fetch, mapa de cuentas,
   paginación, open-in-view. Con el test de rendimiento de 20.000 facturas.
4. **Infraestructura** (OPS-03, OPS-04, OPS-09 a OPS-15) tras D-1/D-2: compose o IaC del proveedor, respaldos con
   restauración automática, métricas y alertas, logs, imágenes sin root, proxy TLS.
5. **Jobs** (OPS-07, OPS-17, OPS-18): ShedLock y registro de ejecuciones.
