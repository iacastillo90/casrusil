# A6 — Calidad y cobertura (auditoría v8, Fase A)

Rama `docs/audit-v8-calidad` desde `origin/integracion` en `5ebb1b5` (2026-12-15). Solo lectura del código:
no se corrigió nada. Los scripts están en `coordinacion/produccion/calidad/scripts/` y los resultados crudos
de las evals en `coordinacion/produccion/calidad/evals-v8-resultados.md`.

Puertos usados por este hilo: backend 8260, Postgres 55560, Redis 6560 (bloque A6: 8260-8269 / 3260-3269 /
55560-55569 / 6560-6569). Datos sintéticos (dataset de `coordinacion/evals-ia`). Ninguna llamada al SII ni a terceros.

## Resumen

| Severidad | Cantidad | Hallazgos |
|---|---:|---|
| P0 | 0 | — |
| P1 | 5 | CAL-01, CAL-02, CAL-03, CAL-04, CAL-05 |
| P2 | 7 | CAL-06, CAL-07, CAL-08, CAL-09, CAL-10, CAL-11, CAL-12 |
| P3 | 1 | CAL-13 |
| ❔ | 1 | Evals de IA contra el modelo (no hay `GEMINI_API_KEY`) |

- **Tests del backend:** 659 tests en 154 clases, 0 fallos, 0 saltados (`./gradlew test`, 4 min 45 s, con Testcontainers).
- **Cobertura del backend (JaCoCo):** 58,5 % de líneas y 47,0 % de ramas en total; **73,7 % de líneas y 56,6 % de
  ramas sin el módulo `energy`** (fuera de la demo por decisión del dueño). Buena parte de la cobertura de líneas viene
  de levantar el contexto de Spring en los tests de integración; la de ramas es la cifra más fiel.
- **Tests del front:** 78 tests en 13 archivos, todos en verde, pero **CI no los corre** (CAL-01). Cobertura 7,1 % de
  líneas; 0 % en las 51 páginas de `app/`. Las 12 specs de Playwright (E2E) cubren flujos, no se miden aquí.
- **TODO/FIXME:** 19 en el backend, 15 de ellos en `energy`; 4 fuera (3 en `fleet`, 1 en `sustainability`). 0 en el front.
- **Evals de IA:** ❔ sin clave. El arnés corre de punta a punta sobre `5ebb1b5` y la verdad de terreno da **39/39**.

## Cobertura del backend por módulo

Medido con `scripts/jacoco.init.gradle` (JaCoCo 0.8.12 inyectado por init script, sin tocar `build.gradle`):

| Módulo | Líneas cubiertas | Líneas | % líneas | % ramas |
|---|---:|---:|---:|---:|
| banking | 0 | 37 | 0.0% | 0.0% |
| b2b | 4 | 119 | 3.4% | 5.9% |
| raíz | 3 | 34 | 8.8% | 0.0% |
| energy | 1259 | 6252 | 20.1% | 6.8% |
| sustainability | 191 | 384 | 49.7% | 28.3% |
| dms | 107 | 202 | 53.0% | 35.3% |
| compliance | 48 | 85 | 56.5% | 62.5% |
| dashboard | 17 | 30 | 56.7% | 0.0% |
| accounting | 2326 | 3555 | 65.4% | 53.4% |
| bankingsync | 282 | 429 | 65.7% | 59.0% |
| wms | 56 | 83 | 67.5% | 0.0% |
| financial_shield | 77 | 111 | 69.4% | 47.7% |
| partners | 73 | 105 | 69.5% | 4.5% |
| shared | 452 | 644 | 70.2% | 55.0% |
| integration_sii | 1405 | 1991 | 70.6% | 62.8% |
| inventory | 200 | 273 | 73.3% | 42.6% |
| fixed_assets | 55 | 73 | 75.3% | 45.5% |
| invoicing | 1262 | 1615 | 78.1% | 51.3% |
| fleet | 113 | 141 | 80.1% | 55.0% |
| ai_assistant | 961 | 1182 | 81.3% | 58.1% |
| crm | 231 | 282 | 81.9% | 83.3% |
| projects | 81 | 98 | 82.7% | 0.0% |
| pos | 271 | 325 | 83.4% | 57.5% |
| annual_close | 122 | 145 | 84.1% | 72.9% |
| sso | 1145 | 1359 | 84.3% | 59.9% |
| fees | 237 | 281 | 84.3% | 63.2% |
| treasury | 335 | 394 | 85.0% | 75.9% |
| procurement | 250 | 291 | 85.9% | 61.2% |
| payroll | 852 | 980 | 86.9% | 62.9% |
| integration_chile_data | 174 | 200 | 87.0% | 62.3% |
| mrp | 66 | 73 | 90.4% | 0.0% |
| period_close | 188 | 202 | 93.1% | 73.2% |
| general_ledger | 7 | 7 | 100.0% | 0.0% |
| **Total** | 12850 | 21982 | **58.5%** | **47.0%** |
| **Total sin energy** | 11591 | 15730 | **73.7%** | **56.6%** |

### Rutas críticas: lo que está bien cubierto

Cálculos de dinero e impuestos con cobertura de ramas alta: `DteTotalsCalculator` 100 %, `AccountingEntryService` 100 %,
`TreasuryAiPredictorServiceImpl` 87,5 %, `IDPCCalculatorService` 90 %, `RLICalculatorService` 83 %, `FolioAllocationService` 83 %,
`DteXmlBuilder` 83 %, `XmlDsigSigner` 81 %, `PayslipCalculator` 79,5 %, `SeveranceCalculator` 78 %, `F29CalculatorService` 78 %,
`PartnerPaymentService` 76 %, `PeriodCloseAuditorService` 74 %. Permisos y multiempresa: `PermissionMatrixTest`
(matriz contra `@PreAuthorize`), `NoTenantFromRequestArchitectureTest` y 4 suites de fugas entre empresas
(`TenantIsolationIntegrationTest`, `TenantLeaksRound2IntegrationTest`, `TenantC7RemainingIsolationIntegrationTest`,
`TenantEnergyIsolationIntegrationTest`), todas en verde.

### Rutas críticas sin test o casi (detalle en CAL-07)

| Clase | Líneas | Ramas | Por qué importa |
|---|---|---|---|
| `integration_sii/infrastructure/parser/RcvXmlParser` | 1/37 (2,7 %) | 0/14 | Convierte la respuesta del RCV en compras y ventas (F29, libros) |
| `accounting/application/service/TaxAuditService` | 4/84 (4,8 %) | 0/34 | Auditoría tributaria (`/accounting/audit`) |
| `accounting/application/service/OpeningBalanceService` | 4/49 (8,2 %) | 0/31 | Saldos de apertura: arrastran a todo el balance |
| `accounting/application/service/DepreciationService` | 4/47 (8,5 %) | 0/13 | Depreciación de activos fijos (gasto y balance) |
| `compliance/application/service/Dj1879GeneratorService` | 4/41 (9,8 %) | 0/6 | DJ 1879 (retenciones de honorarios); además nadie la llama (CAL-12) |
| `accounting/application/service/FinancialRatiosService` | 3/45 (6,7 %) | 0/18 | Indicadores financieros que ve el usuario |
| `accounting/application/service/SiiAuditorService` | 13/70 (18,6 %) | 0/16 | Conciliación con el SII (`/sii/audit`) |
| `integration_sii/application/service/SiiSyncService` | 35/119 (29,4 %) | 6/36 | Sincronización programada con el SII |
| `integration_sii/infrastructure/adapter/out/rest/SiiUploadClient` | 21/64 (32,8 %) | 15/27 | Envío de DTE al SII |
| `integration_sii/infrastructure/adapter/out/soap/SiiDteStatusSoapClient` | 10/54 (18,5 %) | 0/10 | Consulta de estado del DTE |
| `accounting/domain/service/BalanceSheetService` | 23/54 (42,6 %) | 5/26 | Balance general |
| `invoicing/application/service/InvoiceManagementService` | 69/172 (40,1 %) | 18/99 | Alta y edición de facturas |
| `sso/infrastructure/security/LoginRateLimiter` | 21/33 (63,6 %) | 2/10 | Límite de login; la rama `fail-closed` de prod sin test |
| `fees/application/service/FeeReceiptService` | 39/55 (70,9 %) | 3/8 | Boletas de honorarios y retención |

Lista completa por clase: `python3 -I scripts/cobertura-back-por-modulo.py <csv> --clases <módulo>`.

## Cobertura del front por carpeta

| Carpeta | Archivos | Líneas cubiertas | Líneas | % |
|---|---:|---:|---:|---:|
| app (páginas) | 51 | 0 | 1010 | 0.0% |
| features/accounting | 20 | 39 | 455 | 8.6% |
| components/ui | 23 | 8 | 281 | 2.8% |
| features/invoicing | 11 | 52 | 281 | 18.5% |
| lib | 11 | 86 | 152 | 56.6% |
| features/treasury | 11 | 8 | 142 | 5.6% |
| features/payroll | 2 | 0 | 130 | 0.0% |
| components/layout | 6 | 0 | 129 | 0.0% |
| features/settings | 7 | 2 | 125 | 1.6% |
| components/shared | 8 | 9 | 102 | 8.8% |
| features/sii | 3 | 0 | 102 | 0.0% |
| features/auth | 6 | 2 | 75 | 2.7% |
| (otras 28 carpetas) | 63 | 55 | 693 | 7,9 % |
| **Total** | 224 | 261 | 3677 | **7,09 %** (ramas 6,62 %) |

Tabla completa con `scripts/cobertura-front-por-carpeta.py`. Las pantallas se prueban hoy solo con las 12 specs de
Playwright de `e2e/web` (38 casos `test(`) y la matriz de permisos por API de `e2e/api/matrix.mjs` (16 endpoints de los 262
mapeos del backend).

## Hallazgos

### CAL-01 · P1 · Los tests del front no corren en CI

- **Dónde:** `SII-ERP-AI-FRONT/package.json:5-11` (no hay script `test`); `.github/workflows/ci.yml:145-176` (el job
  Frontend corre `npm ci`, `tsc --noEmit`, `npm run lint` y `npm run build`, nunca Vitest). `grep -rn vitest .github/workflows` no
  devuelve nada.
- **Reproducir:** `cd SII-ERP-AI-FRONT && npx vitest run` → 13 archivos, 78 tests en verde; romper uno (p. ej. cambiar el
  esperado de `src/features/invoicing/services/invoice-draft-totals.test.ts`) y abrir un PR: CI queda en verde igual.
- **Impacto:** los únicos tests unitarios de montos del front (totales del borrador de factura, formato CLP, pagos de
  cuentas corrientes, movimientos de caja) no protegen nada; una regresión en cómo se muestran o envían montos pasa a `integracion`.
- **Arreglo:** script `"test": "vitest run"` y un paso `npm test` en el job Frontend de `ci.yml`.
- **Prueba de cierre:** un PR de control con un test roto deja el check "CI OK" en rojo.

### CAL-02 · P1 · La nómina de 2027 no tiene UF ni UTM: abrir un período desde enero falla

- **Dónde:** `SII-ERP-AI-BACK/src/main/resources/db/migration/V2__datos_maestros.sql:343-351` y
  `shared/infrastructure/bootstrap/ErpDataSeeder.java:49-51` cargan `tax_parameters` solo para `YEAR_2024` a `YEAR_2026`.
  `payroll/infrastructure/adapter/PayrollTaxParameterAdapter.java:16-18` busca `YEAR_<año>`; si no está,
  `payroll/application/service/PayrollServiceImpl.java:71-74` lanza "No hay parámetros tributarios (UF/UTM) para 2027"
  salvo que el request traiga `ufValue` y `utmValue`, y el front no los envía (`grep ufValue SII-ERP-AI-FRONT/src` solo los muestra).
  Nada en el código escribe `tax_parameters` aparte del seeder (`grep "new TaxParameterEntity"`).
- **Reproducir:** pila local con datos sintéticos; `POST /api/v1/payroll/periods` (`PayrollController:36`) con el período `2027-01` como ADMIN o HR →
  error con el mensaje de arriba. ❔ verificado en el código y en la migración; no ejecutado en esta ronda.
- **Impacto:** desde el 1 de enero de 2027 (en 17 días) ninguna empresa puede procesar remuneraciones sin cargar los valores a mano.
  Además el modelo usa **un solo valor de UTM y UF por año** (el de enero, según el comentario del seeder), mientras el impuesto
  único se calcula con la UTM del mes: se deriva a A4 (TRB) para confirmar con fuente oficial; *requiere confirmación de un profesional*.
- **Arreglo:** cargar los valores por mes (UF del último día y UTM del mes) desde `economic_indicators` o una migración por
  período, con un aviso cuando falten; no depender de un año fijo.
- **Prueba de cierre:** test de integración que abre `2027-01` con los parámetros cargados y uno que, sin ellos, devuelve un
  error con código estable en vez de 500/400 genérico.

### CAL-03 · P1 · Datos de demostración inventados se insertan en toda base nueva, también en producción

- **Dónde:** `SII-ERP-AI-BACK/src/main/java/com/casrusil/siierpai/shared/infrastructure/bootstrap/ErpDataSeeder.java:21-88`:
  `@Component` con `@PostConstruct` y **sin `@Profile`**. Inserta en la empresa fija `00000000-0000-0000-0000-000000000001`
  una lista de materiales, una orden de trabajo, dos activos fijos ("Camioneta Reparto Ford" por $15.000.000 y "Servidor Dell"
  por $3.500.000), dos ubicaciones y una tarea de picking, y dos documentos con URL inventadas (`https://s3.aws.com/doc.pdf`).
  Los errores se tragan con `System.err.println` (línea 85-87).
- **Reproducir (hecho en esta ronda):** Postgres vacío en 55560, backend de `5ebb1b5` arrancado, y
  `select count(*) from <tabla> where company_id='00000000-0000-0000-0000-000000000001'` →
  `fixed_assets` 2, `mrp_boms` 1, `wms_locations` 2, `wms_picking_tasks` 1, `corporate_documents` 2.
- **Impacto:** datos ficticios en la base de producción (activos por $18,5 millones), un id de empresa reservado que nadie
  creó, y un fallo silencioso si la inserción falla.
- **Arreglo:** borrar el seeder (los `tax_parameters` ya vienen de V2) o limitarlo a `@Profile("dev")`; migración que borre
  lo ya sembrado en esa empresa si existe en algún entorno.
- **Prueba de cierre:** test de integración con perfil `prod` (o sin perfil) que, tras arrancar, encuentra 0 filas de esa empresa.

### CAL-04 · P1 · El correo ignora la configuración: usuario y clave fijos en código

- **Dónde:** `SII-ERP-AI-BACK/src/main/java/com/casrusil/siierpai/shared/infrastructure/config/MailConfig.java:15-31`: para todo
  perfil salvo `e2e` define un `JavaMailSender` propio con `smtp.gmail.com`, usuario `user@example.com`, clave `"password"` y
  `mail.debug=true`. Al existir ese bean, la autoconfiguración de Spring Boot no crea el suyo, así que `spring.mail.*`
  (`application.properties:16-21`, `MAIL_USERNAME`, `MAIL_PASSWORD`) no se usa.
- **Reproducir:** arrancar con `MAIL_USERNAME`/`MAIL_PASSWORD` válidos e invitar a un usuario (`POST /api/v1/sso/users/invite`)
  → el envío se autentica como `user@example.com` y falla. ❔ no ejecutado: el entorno de la auditoría no tiene salida a SMTP.
- **Impacto:** no salen las invitaciones (`UserInvitationService:127`), el correo de bienvenida (`SsoUserManagementService:73`),
  el envío de facturas al cliente (`InvoiceDispatchService:81`) ni los reportes. `mail.debug=true` vuelca la sesión SMTP a la
  salida estándar (deriva a A1 y A2: posible fuga de destinatarios y contenido a los logs).
- **Arreglo:** borrar el bean de `MailConfig` y dejar la autoconfiguración con `spring.mail.*`; `mail.debug` apagado.
- **Prueba de cierre:** test de contexto que verifica que el `JavaMailSender` usa el host y usuario de las propiedades.

### CAL-05 · P1 · La IA de documentos usa un modelo de Gemini fijo y retirado

- **Dónde:** `dms/infrastructure/adapter/out/ai/GeminiApiClient.java:29-30` fija `gemini-1.5-pro` en la URL (lectura de facturas
  con IA en `InvoiceAiReaderService`, `DmsServiceImpl` y `AiFinancialAnalyst`). `coordinacion/evals-ia/start-back.sh` y el job E2E
  de `ci.yml` usan `GEMINI_MODEL_NAME=gemini-1.5-flash` por omisión.
- **Fuente:** la página oficial de modelos retirados de Google ya no lista la familia 1.5 entre los disponibles
  (https://ai.google.dev/gemini-api/docs/deprecations, actualizada el 2026-10-22, consultada el 2026-12-15) y el foro oficial
  responde el 2026-04-30 que `gemini-1.5-flash` "is deprecated and no longer supported"
  (https://discuss.ai.google.dev/t/404-error-models-gemini-1-5-flash-not-found-on-paid-api-tier/142428, consultado el 2026-12-15).
  ❔ no verificado con una llamada real (no hay clave).
- **Impacto:** con una clave real, la lectura de documentos responde error y las evals saldrían ❔ por el modelo, no por la IA.
  La clave va en la query string (`?key=`), que suele quedar en logs de proxies: deriva a A1.
- **Arreglo:** modelo por propiedad (`gemini.model-name`) con un modelo vigente que elija el dueño (es decisión de costo);
  clave en la cabecera `x-goog-api-key`.
- **Prueba de cierre:** test unitario que verifica que la URL usa el modelo configurado y que la clave no está en la URL.

### CAL-06 · P2 · El reporte semanal se envía a una dirección fija

- **Dónde:** `accounting/infrastructure/web/ReportingController.java:76-87` (`POST /api/v1/reports/weekly/generate`):
  `String userEmail = "user@example.com";`. Es A12 de `DEUDA-TECNICA.md`, sigue pendiente.
- **Impacto:** el reporte de una empresa nunca llega a quien lo pide; si el dominio de prueba recibiera correo, sería una fuga.
- **Arreglo:** correo del usuario autenticado (`UserContext`).
- **Prueba de cierre:** test del controlador que verifica que `WeeklyReportService` recibe el correo del usuario de la sesión.

### CAL-07 · P2 · Lógica de dinero e impuestos sin test

- **Dónde:** la tabla "Rutas críticas sin test o casi" de arriba (JaCoCo sobre `5ebb1b5`).
- **Reproducir:** `bash scripts/medir-cobertura.sh .` y `python3 -I scripts/cobertura-back-por-modulo.py
  SII-ERP-AI-BACK/build/reports/jacoco/test/jacocoTestReport.csv --clases accounting`.
- **Impacto:** saldos de apertura, depreciación, parseo del RCV, auditoría tributaria, balance y envío al SII pueden cambiar sin
  que ningún test lo note. A4 entrega casos a mano que sirven de base.
- **Arreglo:** un test por clase de la tabla con un caso calculado a mano (los de A4 cuando existan).
- **Prueba de cierre:** cada clase de la tabla con ≥ 70 % de ramas.

### CAL-08 · P2 · CI no mide cobertura ni tiene umbral

- **Dónde:** `SII-ERP-AI-BACK/build.gradle` no aplica `jacoco`; `.github/workflows/ci.yml` no publica cobertura.
- **Impacto:** nada impide que la cobertura de las rutas críticas baje en cada PR.
- **Arreglo:** JaCoCo en `build.gradle` y un umbral por paquete crítico (`accounting`, `integration_sii`, `invoicing`,
  `payroll`, `annual_close`, `sso`) con `jacocoTestCoverageVerification`, empezando por el valor de hoy.
- **Prueba de cierre:** un PR que borre un test de esos paquetes falla en CI.

### CAL-09 · P2 · La descarga del RCV arma un pedido "simulado"

- **Dónde:** `integration_sii/infrastructure/adapter/out/soap/SiiRcvSoapClient.java:36-40`: "For the purpose of this exercise,
  we'll simulate a request structure"; el sobre usa la operación `getEstDteAv` con `Periodo` y `Operacion`. Es la ruta real
  (`RcvDownloadService` `@Primary` → `SiiSoapAdapter:36`). El parser de la respuesta (`RcvXmlParser`) tiene 2,7 % de cobertura
  y el test del cliente (`SiiRcvSoapClientTest`) solo simula el HTTP.
- **Impacto:** si el SII no responde con el formato que espera el parser, la sincronización del RCV no trae nada o falla. ❔ no
  verificado contra el SII (prohibido en esta fase): se deriva a A3, que tiene las fuentes oficiales del servicio de RCV.
- **Arreglo:** lo define A3 con la especificación oficial; luego un test con una respuesta real anonimizada.
- **Prueba de cierre:** test de `RcvXmlParser` con un archivo del ambiente de certificación (datos sintéticos).

### CAL-10 · P2 · Un valor inventado sigue saliendo por la API: salud financiera = 75

- **Dónde:** `sustainability/infrastructure/adapter/in/rest/SustainabilityMetricsController.java:78-79`
  (`GET /api/v1/sustainability/metrics/score`): `financialHealth = new BigDecimal("75.0"); // Placeholder`, y con él calcula
  el nivel de riesgo. El front no usa este endpoint (usa `/sustainability/score`), pero está expuesto. Es A43, pendiente.
- **Arreglo:** devolver `null` y "sin datos", como el resto de `/sustainability` tras D11, o retirar el endpoint.
- **Prueba de cierre:** test del controlador: sin datos, `financialHealth` es `null`.

### CAL-11 · P2 · Revocación de tokens: la consulta sigue abierta si Redis cae, también en producción

- **Dónde:** `sso/infrastructure/security/TokenBlacklistService.java:84-90`: `isBlacklisted` devuelve `false` ante cualquier
  error de Redis, sin mirar `security.redis.fail-closed` (que sí usan el logout, línea 68-69, y `LoginRateLimiter`).
  `application-prod.properties:63` pone `fail-closed=true`.
- **Impacto:** con Redis caído, un token revocado por logout vuelve a servir. B04 de `DEUDA-TECNICA.md` quedó cerrado solo en
  la escritura. Se deriva a A1.
- **Arreglo:** con `fail-closed`, `isBlacklisted` responde 503 en vez de dejar pasar.
- **Prueba de cierre:** test con Redis caído y `fail-closed=true`: un request con token responde 503.

### CAL-12 · P2 · Código muerto en rutas de dinero e impuestos

Clases que ningún otro archivo de `src/main` nombra y que no son controlador, entidad, listener ni job
(`scripts/back-sin-referencias.sh`, filtrado a mano; sin contar `energy`, 35 candidatos más):

| Clase | Nota |
|---|---|
| `integration_sii/application/service/SiiRcvService` | Segunda implementación de `DownloadRcvUseCase`; gana `RcvDownloadService` (`@Primary`) |
| `compliance/application/service/Dj1879GeneratorService` | Genera la DJ 1879 pero no hay endpoint ni job que la llame |
| `payroll/application/service/PayslipPdfExporter` | PDF de liquidación sin uso (3,6 % de cobertura) |
| `period_close/application/service/DepreciationServiceImpl` | Clase vacía de 12 líneas que remite a `accounting/.../DepreciationService` |
| `accounting/application/service/AccountValidationService`, `treasury/application/service/CashflowPredictorService`, `inventory/application/service/InventoryExcelExporter`, `inventory/application/service/analytics/InventoryForecastService`, `invoicing/infrastructure/audit/InvoiceAuditService`, `partners/application/service/PartnerManagementService`, `invoicing/infrastructure/parser/DteXmlParser` | `@Service`/`@Component` sin inyecciones en `main` |

Front (`scripts/front-sin-importadores.sh`): `components/ui/{avatar,command,separator}.tsx`,
`features/auth/types/auth-requests.types.ts`, `features/dashboard/hooks/useRecentActivity.ts`, `features/invoicing/index.ts`,
`features/sustainability/components/SustainabilityCard.tsx`, `test/setup.ts`.

- **Impacto:** cuesta saber qué camino es el real (dos servicios de RCV; una DJ 1879 que parece existir). Los scripts dan
  candidatos: confirmar con el dueño de cada zona antes de borrar.
- **Arreglo:** borrar o conectar, uno por uno.
- **Prueba de cierre:** los dos scripts no listan esas clases.

### CAL-13 · P3 · TODO y valores fijos que quedan

- `fleet/application/listener/VehicleChargingListener.java:43,73,95`: 3 TODO (A33-A35); el consumo por vehículo no se calcula.
- `dms/application/service/AutomatedAccountingService.java:31-35`: cuentas `510101`, `110801` y `210101` fijas en el asiento
  automático (F14, pendiente).
- `shared/infrastructure/config/MinioConfig.java:49`: respaldo a `http://localhost:9000` con credenciales `none` (F12).
- `bankingsync/infrastructure/adapter/out/rest/FintocOpenBankingClient.java:53`: URL de Fintoc fija (F10).
- `SII-ERP-AI-FRONT/src/lib/constants.ts:127` y `src/features/invoicing/services/invoice.service.ts:142`: `IVA_RATE = 0.19`
  repetida en dos archivos (la tasa es legal; solo conviene una definición).

## Evals de IA

**❔ no ejecutadas contra el modelo: no hay `GEMINI_API_KEY` en el entorno.** Lo que sí se hizo, sobre `5ebb1b5`:

1. Backend en 8260 con Postgres 55560 y Redis 6560 vacíos (Flyway aplicó todas las migraciones).
2. `seed.mjs` cargó el dataset sintético (empresa A, empresa B como señuelo de fugas, 8 facturas de A) y
   `seed-employees.sh` los 2 empleados.
3. `run-evals.mjs`: **verdad de terreno 39/39** (los 39 esperados coinciden con lo que hoy responden los endpoints
   deterministas); el chat responde en los 39 casos el mensaje de error seguro con referencia, sin el error crudo del proveedor.
   Resultado: `coordinacion/produccion/calidad/evals-v8-resultados.md`.

Arnés listo: `start-back.sh` acepta ahora `BACK_PORT`, `FRONT_PORT`, `POSTGRES_PORT` y `REDIS_PORT` (antes el puerto 8134
estaba fijo). Para correrlo con clave, ver `coordinacion/evals-ia/casos.md`; pasar también `GEMINI_MODEL_NAME` con un modelo
vigente (CAL-05), porque el valor por omisión, `gemini-1.5-flash`, ya no está disponible. Meta: ≥ 80 % exacto y 0 alucinaciones.

## Revisión de `DEUDA-TECNICA.md`

### Cerrado en el código pero no marcado

| id | Qué se ve hoy | Quién lo cerró |
|---|---|---|
| A11 | `AuditController` sin el `AUDIT_READ` comentado; rige `@PreAuthorize("hasAnyRole('ADMIN','AUDITOR')")` de la clase (línea 33) | — |
| A36 | Sin TODO en `TokenRefreshScheduler`; certificado por empresa en `SiiCertificateProvider` | D8 (PR 79) |
| A37 | `DtesDownloadedListener:73` usa `event.bookType()` | D9 (PR 85) |
| A39 | `PosServiceImpl:125` emite la boleta (DTE 39) | B35 (PR 109) |
| A41, A42 | `UserInvitationService` valida duplicados y toma el invitador de `UserContext` (líneas 201-210) | D3 (PR 77) |
| B03, F06 | `AnomalyDetectionService:72`: el error se propaga, sin el promedio fijo de $500.000 | D3 |
| B06, B07 | `PosTransactionListener` ya no existe; errores de procesamiento en `V21` | D3 |
| C06 | `DocumentIndexingService:142-151` usa `search(EmbeddingSearchRequest)` | D2 (PR 75) |
| D05, D06, D07, D08 | `InventoryDashboard`, `PayrollDashboard`, `CelebrationOverlay`, `DateRangePicker`, `PeriodSelector` ya no existen | — |
| E02 | `F29CalculatorService` sin métodos `@Deprecated` | D3 |
| F01, F02, F03 | `PayrollServiceImpl` y `PayslipCalculator` sin tasas fijas; leen `PayrollLegalRates` y UF/UTM de parámetros (ver CAL-02) | — |
| F07 | `AuditController:137`: período por omisión = mes en curso | D3 |
| F08 | Sin `EMPRESA_PROPIA` en el código | D3 (V22) |
| F11 | `MindicadorAdapter:45`: URL por propiedad `app.indicators.mindicador-url` | — |
| G02 | `npx eslint .`: 1 warning en todo el front (solo G03) | — |
| H03, H04, H05 | Dependencias mayores del front subidas, `ai@3` quitado | D6 (PR 82) |
| H08, H09 | Tika por constraint y bcprov 1.78.1 | D2 (PR 75) |
| H10 (en parte) | Dependabot semanal configurado | D1 (PR 72) |
| IA-01 | "en curso" → cerrado: `CashFlowProjectionService` usa la proyección de tesorería | H6 (PR 73) |

### Sigue abierto

A04 y A05 (comentarios desactualizados), A12 (= CAL-06), A16-A35 (energía y flota), A38 (`findOpenInvoices` en memoria),
A40 (la recepción de OC no publica evento), A43 (= CAL-10), B04 (= CAL-11, cerrado solo en la escritura), B05 (cerrado en
prod con `fail-closed`; sin test de esa rama: `LoginRateLimiter` 2/10 ramas), B08, B09, B10 (hoy 206 bloques `catch` en
`src/main`, eran 176), C02 (6 `@MockBean` en `SsoIntegrationTest`), C07, D09, D10, F09 (= CAL-05), F10, F12, F14, G03,
H08-a, V5-01 (`OpenDocumentsService.paymentsByInvoice` sigue recorriendo todos los asientos), D4-01
(`InvoiceJpaAdapter:197-203` hace `findAll()` de todas las empresas; lo usa `PeriodCloseAuditorService:148`), D4-02.
❔ no verificado en esta ronda: C08, F13, H06.

### Falta registrar

CAL-01 (tests del front fuera de CI), CAL-02 (UF/UTM 2027 y por año), CAL-03 (`ErpDataSeeder` en producción), CAL-04
(`MailConfig`), CAL-08 (sin umbral de cobertura), CAL-09 (RCV "simulado"), CAL-12 (código muerto, incluido `SiiRcvService`).
No se editó `DEUDA-TECNICA.md` en esta fase (solo lectura); se propone hacerlo en la Fase C, junto con cada arreglo.

## Scripts

| Script | Qué hace |
|---|---|
| `calidad/scripts/medir-cobertura.sh` | Corre los tests con cobertura de backend y front y escribe las tablas |
| `calidad/scripts/jacoco.init.gradle` | Init script de Gradle que agrega JaCoCo sin tocar `build.gradle` |
| `calidad/scripts/cobertura-back-por-modulo.py` | Tabla por módulo o por clase desde el CSV de JaCoCo |
| `calidad/scripts/cobertura-front-por-carpeta.py` | Tabla por carpeta desde el `coverage-summary.json` de Vitest |
| `calidad/scripts/criticas-sin-test.sh` | Clases de dinero, impuestos o permisos que ningún test nombra (aproximación; JaCoCo manda) |
| `calidad/scripts/back-sin-referencias.sh` | Clases del backend que nadie nombra (candidatos a código muerto) |
| `calidad/scripts/front-sin-importadores.sh` | Archivos del front que nadie importa |
