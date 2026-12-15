# Estado del proyecto — SII-ERP AI (Casrusil)

Archivo de estado. Se actualiza cada vez que se integra un PR en `integracion`. Nadie toca `main`.

## Ronda v8 — preparación para producción (desde el 2026-12-15)

Objetivo: dejar el sistema listo para operar con clientes reales (seguro, correcto en lo tributario y lo contable,
alineado con la normativa de datos personales, certificable ante el SII y operable). Cada conclusión con evidencia
verificable; lo no verificado va marcado ❔. Entregas en `coordinacion/produccion/`.

**`main` sigue congelado:** solo entra en la Fase E, como lanzamiento, con la aprobación explícita de Iván. Ningún hilo
hace el paso de `integracion` a `main`. **No se lanza ningún arreglo sin el OK de Iván** (después de la Fase B).

| Fase | Qué | Estado |
|---|---|---|
| A | Auditorías en paralelo, solo lectura del código (A1 a A6) | en curso |
| B | Consolidación y triage en `coordinacion/produccion/HALLAZGOS-V8.md` (coordinador); se detiene y espera a Iván | pendiente |
| C | Arreglos por zona de código: primero P0, luego P1, cada uno con su prueba | pendiente (requiere OK de Iván) |
| D | Verificación final: auditoría v8 funcional, re-test de seguridad, staging con certificación SII, restauración cronometrada | pendiente |
| E | GO / NO-GO (`coordinacion/produccion/GO-NO-GO.md`); paso a `main` solo con aprobación de Iván | pendiente |

| Hilo | Rama | Entrega | Estado |
|---|---|---|---|
| A1 — Seguridad de la aplicación | `docs/audit-v8-seguridad` | `coordinacion/produccion/` | en curso |
| A2 — Datos personales (Ley 19.628 / 21.719) | `docs/audit-v8-datos` | `coordinacion/produccion/` | en curso |
| A3 — Certificación SII y facturación electrónica | `docs/audit-v8-sii` | `coordinacion/produccion/` | en curso |
| A4 — Corrección tributaria, contable y de remuneraciones | `docs/audit-v8-tributario` | `coordinacion/produccion/` | en curso |
| A5 — Operación, infraestructura, rendimiento y resiliencia | `docs/audit-v8-operacion` | `coordinacion/produccion/` | en curso |
| A6 — Calidad y cobertura | `docs/audit-v8-calidad` | `coordinacion/produccion/CALIDAD.md` | entregado: 0 P0, 5 P1, 7 P2, 1 P3; evals de IA ❔ sin clave (verdad de terreno 39/39) |

Severidades: P0 bloquea producción · P1 corregir antes de salir · P2 primeras semanas · P3 mejora.
Prefijos de hallazgos: SEC, DAT, SII, TRB, OPS, PERF, CAL. Puertos por hilo en bloques 82xx/32xx/555xx/65xx sin repetir
(A6: 8260-8269 / 3260-3269 / 55560-55569 / 6560-6569); nunca 8080/8081.

---

Historia de la ronda v6 → v7:

## Medición vigente (auditoría v7, `coordinacion/AUDITORIA-FRONT-7.md`)

Medida sobre `integracion` en `3100917` (después de D12).

| Rol | ✅ | 🟡 | ❌ | ❔ | v6 (✅) |
|---|---|---|---|---|---|
| ADMIN (43 páginas) | 39 (90,7%) | 1 | 0 | 3 | 35 (81,4%) |
| ACCOUNTANT, su menú (20) | 18 (90,0%) | 1 | 0 | 1 | 14 (70,0%) |
| SALES, su menú (7) | 6 (85,7%) | 1 | 0 | 0 | 6 (85,7%) |

Sobre lo verificable (sin las 3 páginas que necesitan certificado y token SII reales): ADMIN 39 de 40 (97,5%), ACCOUNTANT 18 de 19 (94,7%), SALES 6 de 7 (85,7%). Lo que falta en los tres roles es el panel, por un defecto menor del front (F44). Fugas entre empresas: ninguna en 44 pruebas.

## PR integrados en esta ronda

| Fecha | PR | Hilo | Qué cierra |
|---|---|---|---|
| 2026-12-13 | [#69](https://github.com/iacastillo90/casrusil/pull/69) `fix/v6-backend` | H1 | B33 (vencimiento real al guardar + migración V19), B34 (tesorería solo con documentos contabilizados; los demás aparte como "sin contabilizar"), B32 (sobrepago con montos en CLP y `PAYMENT_EXCEEDS_BALANCE`), B30 (Escudo Financiero con la proyección real de `/treasury`), F35-back (errores con código estable y en español). B18 solo diagnosticado. CI del PR y E2E manual (run 49192807127) en verde sobre `10e1baf`. Merge `c8b940c`; E2E de `integracion` en verde (run 49193490714). |
| 2026-12-13 | [#72](https://github.com/iacastillo90/casrusil/pull/72) `chore/ci-e2e-y-dependabot` | D1 | La E2E corre en un PR si cambia el backend, el front o `e2e/` (y siempre en push a `integracion` y en `workflow_dispatch`); check único "CI OK" que falla si un job requerido se salta o falla; caché de Gradle y reintento ante 429 de Maven Central; `dependabot.yml` semanal y agrupado (gradle, npm, github-actions) hacia `integracion` (H10). CI OK y E2E del PR en verde sobre `3fd3d99`. Merge `27d413b`; CI de `integracion` en verde con backend, front y E2E (run 49195787180). |
| 2026-12-13 | [#73](https://github.com/iacastillo90/casrusil/pull/73) `fix/proyeccion-ia` | H6 | `CashFlowProjectionService.projectCashFlow` usa la proyección de `/treasury` (regla de B34), sin duplicar la lógica (nuevo `OpenDocumentsUseCase`); el contexto de la IA dice "sin datos suficientes" en vez de inventar montos; "Facturas pendientes" del panel con el criterio de tesorería (`pendingCount`, `pendingTotal`, `unpostedCount`, `unpostedTotal`). Rama actualizada con `integracion` tras D1; CI OK y E2E en verde sobre `722cfb1`. Merge `5165d34`; CI de `integracion` en verde con backend, front y E2E (run 49197291884). |
| 2026-12-13 | [#70](https://github.com/iacastillo90/casrusil/pull/70) `fix/v6-front` | H2 | F31, F32, F34 a F43 y lo que dejó H1: traducción de los códigos de error, documentos "sin contabilizar" en `/treasury`, widget del Escudo con `INSUFFICIENT_DATA`, `dueDateSource`, tarjeta "Facturas pendientes" con el dato de H6. Rebaseado sobre `5165d34` y probado contra el backend con H1 y H6 (E2E local 29/29). CI OK y E2E en verde sobre `9947ff4`. Merge `82c3e88`; CI de `integracion` en verde (run 49198697135). |
| 2026-12-13 | [#81](https://github.com/iacastillo90/casrusil/pull/81) `perf/consultas-compliance` | D4 | V5-02: alertas de acuse de recibo con una consulta de compras de los últimos 8 días e índice (`V20__indice_compras_acuse_recibo.sql`). CI OK y E2E en verde sobre `a2cb1cd`. Merge `f01501a`; CI de `integracion` en verde con backend, front y E2E (run 49199958147). |
| 2026-12-14 | [#77](https://github.com/iacastillo90/casrusil/pull/77) `fix/errores-silenciosos` | D3 | B03 + F06, B06 + B07, F07, F08, A41 + A42, E02: errores de procesamiento de facturas registrados (`V21__errores_procesamiento_facturas.sql`) y RUT propio en importaciones (`V22__rut_propio_importaciones.sql`). Rebaseado sobre `d13c591` y renumerado a V21-V22; CI OK y E2E en verde sobre `f8a7a8d`. Merge `b98f864`; CI de `integracion` en verde con backend, front y E2E (run 49201832720 seguridad, 49201832745 CI). |
| 2026-12-14 | [#85](https://github.com/iacastillo90/casrusil/pull/85) `fix/rcv-tipo-libro` | D9 | Las ventas sincronizadas del RCV ya no se clasifican como compras; corrección de los datos ya mal clasificados (`V23__rcv_ventas_mal_clasificadas.sql`). Rebaseado sobre `b98f864`; CI OK y E2E en verde sobre `b954f8b`. Merge `8baba81`; CI de `integracion` en verde con backend, front y E2E (run 49203009744). |
| 2026-12-14 | [#74](https://github.com/iacastillo90/casrusil/pull/74) `feat/v6-pantallas-faltantes` | H3 (backend) | Reclasificación de 4299/5299, `GET /payroll/payslips` y `/accounting/reclassifications`. Sin migraciones; saltos de línea CRLF restaurados en los 3 archivos de `AccountingEntry*` (diff real de 7, 7 y 12 líneas). Rebaseado sobre `8baba81`; CI OK y E2E en verde sobre `0214465`. Merge `8390a8c`; CI de `integracion` en verde con backend, front y E2E (run 49204929409). |
| 2026-12-14 | [#84](https://github.com/iacastillo90/casrusil/pull/84) `feat/v6-pantallas-faltantes-front` | H3 (front) | F39 (alta y edición de empleados, solo ADMIN y HR), nómina por período, alta de activos fijos, pantalla de reclasificación 4299/5299 y textos de `/onboarding`. Rebaseado sobre `8390a8c`; CI OK y E2E 35/35 sin casos saltados sobre `c9c0ad1`. Merge `7b45710`; CI de `integracion` en verde con backend, front y E2E (run 49205768739). |
| 2026-12-14 | [#82](https://github.com/iacastillo90/casrusil/pull/82) `chore/front-deps-mayores` | D6 | Dependencias mayores del front (H03, H04, H05); quita `ai@3` y `src/app/actions.tsx` (grep sin importadores; el chat va por el backend, `/ai/conversations`). Rebaseado sobre `7b45710`; CI OK, Frontend y E2E 35/35 sobre `8da9aa0`. Merge `15ef84e`; CI de `integracion` en verde con backend, front y E2E (run 49215218624). |
| 2026-12-14 | [#75](https://github.com/iacastillo90/casrusil/pull/75) `fix/dependencias-seguridad-back` | D2 | H08 opción (b): Tika por constraint; H09: bcprov 1.78.1; C06 (`DocumentIndexingService`). Sin migraciones. Actualizado con `integracion` en `15ef84e`; CI OK, Backend y E2E en verde sobre `92ea7db`. Merge `b1e1465`; CI de `integracion` en verde con backend, front y E2E (run 49216095093). |
| 2026-12-14 | [#90](https://github.com/iacastillo90/casrusil/pull/90) | D10 | Límite de intentos de login sin bypass por `X-Forwarded-For` (`ClientIpResolver`) y matriz de permisos verificada: `PermissionMatrixTest.documentedMatrixMatchesCode` falla si `MATRIZ-PERMISOS.md` no coincide con los `@PreAuthorize`. Sin migraciones. CI OK, Backend y E2E en verde sobre `c4ee2d3`. Merge `6ee0689`; CI de `integracion` en verde con backend, front y E2E (run 49217020334). |
| 2026-12-14 | [#79](https://github.com/iacastillo90/casrusil/pull/79) `fix/onboarding-certificado-firmante` | D8 | Certificado de persona natural (representante o firmante) con RUT distinto al de la empresa; RUT del titular en RutEnvia (A-8); certificado por empresa en `SiiCertificateProvider`, con `sii.certificate.global-fallback` en `false` por defecto. Migración renumerada a `V24__certificado_firmante.sql`; `MATRIZ-PERMISOS.md` con `GET /api/v1/company/onboarding/certificate` (ADMIN). Rebaseado sobre `6ee0689`; CI OK, Backend y E2E en verde sobre `07a0ae1`. Merge `cf870f2`; CI de `integracion` en verde con backend, front y E2E (run 49218471294). |
| 2026-12-14 | [#76](https://github.com/iacastillo90/casrusil/pull/76) `docs/staging-100` | D5 | Pila de staging reproducible (`docker-compose.staging.yml`, `docs/despliegue/`, `coordinacion/STAGING.md`) con `SII_CERTIFICATE_GLOBAL_FALLBACK=false` y el certificado del representante o firmante de D8; `env.staging.example` solo con marcadores. Sin migraciones. CI OK sobre `0cff970` (backend, front y E2E saltados por el filtro de rutas); el hilo levantó la pila sobre `cf870f2` y Flyway aplicó V1 a V24. Merge `a7d463a`; CI de `integracion` en verde con backend, front y E2E (run 49219343105). |
| 2026-12-14 | [#91](https://github.com/iacastillo90/casrusil/pull/91) | D11 | Mocks y datos inventados fuera: se borra `create_mocks.py`; `ChargingEventListener` sin costo de kWh fijo ni empresa por defecto; se quita `PartnerLedgerListener`; `CrmServiceImpl` emite el evento de la cotización aceptada; `GreenCreditScoringService` y el simulador CORFO (B18) muestran "sin datos" en vez de parámetros inventados; energía fuera del menú y documentada en `DEUDA-TECNICA.md`. Sin migraciones. Rebaseado sobre `a7d463a`; CI OK, Backend, Frontend y E2E en verde sobre `906c9ee`. Merge `42dc4b8`; CI de `integracion` en verde con backend, front y E2E (run 49220692995). |
| 2026-12-14 | [#100](https://github.com/iacastillo90/casrusil/pull/100) | D10 | `pendiente.md`: cada valor de clave reemplazado por un texto de redacción, dejando el nombre de la variable (5 valores). Sin código. CI OK y gitleaks en verde sobre `643a45f`. Merge `c187659`; CI de `integracion` en verde con backend, front y E2E (run 49259166260). |
| 2026-12-14 | [#101](https://github.com/iacastillo90/casrusil/pull/101) `fix/quitar-claves-pendiente` | S1 | `.gitleaks.toml` con la regla `env-secret-assignment` (variables con PASSWORD, SECRET, API_KEY o TOKEN escritas en claro, también en `.md`) y `.gitleaksignore` con las huellas históricas aceptadas (sin valores). Actualizado con `integracion` tras el PR 100; CI OK y gitleaks en verde sobre `e329aa1`. Merge `d496d63`; CI y Security Scan de `integracion` en verde (runs 49260200192 y 49260200179). |
| 2026-12-14 | [#102](https://github.com/iacastillo90/casrusil/pull/102) `feat/factura-desde-cotizacion` | D12 | Factura desde cotización como BORRADOR (no emite), con precios netos heredados y DTE 33 o 34 según ítems y régimen; la emisión pasa por "Revisar y emitir". Simulador CORFO "no disponible" en `/sustainability`. Migración `V25__borradores_factura_desde_cotizacion.sql`; `MATRIZ-PERMISOS.md` con los endpoints nuevos. CI OK, Backend, Frontend y E2E 41/41 sobre `49cd7b0`. Merge `3100917`; CI de `integracion` en verde con backend, front y E2E (run 49262860383). |
| 2026-12-14 | [#105](https://github.com/iacastillo90/casrusil/pull/105) `docs/auditoria-front-7` | H5 | Auditoría v7 (solo docs, capturas y scripts; los scripts leen las claves de un archivo fuera del repo). CI OK sobre `53dc901`. Merge `58168f8`; CI de `integracion` en verde con backend, front y E2E (run 49269262760). |

## Decisiones del dueño (Iván)

- **2026-12-13 — B34:** la tesorería proyecta solo documentos con asiento. Los que no tienen asiento (p. ej. emitidos que el SII aún no acepta) se muestran aparte como "sin contabilizar" y no se suman al saldo. Es la misma regla de cuentas corrientes, del cierre y del registro de pagos.
- **2026-12-13 — B30/B18:** diagnóstico aprobado.
- **2026-12-13 — Pasaporte verde y ofertas del Escudo:** cambio aceptado. Sin registros de huella, el puntaje queda `SIN_DATOS` (antes daba 85 puntos y "Crédito Verde Pre-Aprobado"), y las ofertas ya no muestran tasas ni ahorros inventados.
- **2026-12-13 — D2 (PR 75):** aprobadas la opción (b) de H08 (Tika 3.2.2+ por constraint), bcprov 1.78.1 y C06. La opción (a), subir langchain4j, queda como deuda y no se lanza ahora.
- **2026-12-13 — D8:** el certificado digital es de una persona natural (representante legal o firmante autorizado), nunca de la sociedad. La autorización del firmante la valida el SII al recibir el envío.
- **2026-12-13 — Permisos de `/payroll`:** el alta y edición de empleados queda para ADMIN y HR. El contador (ACCOUNTANT) no maneja remuneraciones y sigue sin acceso a ninguna parte de `/payroll`. `MATRIZ-PERMISOS.md` no cambia.
- **2026-12-13 — D9:** las ventas del RCV clasificadas como compras son un error contable serio; se corrige en un hilo propio después de D3.
- **2026-12-13 — V19:** el +30 de la migración es fijo, porque una migración no lee `app.cuentas.plazo-pago-dias`. Una factura antigua al contado con vencimiento igual a la emisión pasa a emisión + 30, porque con los datos antiguos no se distingue del valor por defecto.
- **2026-12-14 — Seguridad (S1):** el dueño revoca y rota las claves de Google y pasa el repo a privado. Un PR corto (`fix/quitar-claves-pendiente`) reemplaza cada valor versionado por `<redactada>` dejando el nombre de la variable, sin reescribir el historial (las claves quedan revocadas), y ajusta `.gitleaks.toml` si gitleaks no las detectaba. Va primero en la cola.
- **2026-12-14 — Issues #39 a #42:** se cierran con evidencia. #39 queda por confirmar con un CAF real en staging.
- **2026-12-14 — Factura desde cotización (D12):** crea un BORRADOR, no emite. Los precios NETOS se heredan de la cotización sin reconvertir. El tipo de DTE se deduce de los ítems y del régimen: 33 por omisión, 34 si todo es exento. La emisión pasa por "Revisar y emitir".
- **2026-12-14 — CORFO (D12):** no hay fuente oficial. El simulador se oculta o queda como "no disponible" en `/sustainability`, sin umbrales ni porcentajes inventados; se retoma cuando el dueño entregue el documento del programa.

## Numeración de migraciones Flyway

Por orden de merge, para que Flyway nunca vea una versión menor que la última aplicada: **D4 → V20** (integrada), **D3 → V21 y V22** (integrada), **D9 → V23** (integrada) y **D8 → V24** (integrada) y **D12 → V25** (integrada). La siguiente libre es V26. Antes de cada merge, el hilo dueño renumera a la siguiente libre, rebasea y repite CI y E2E. El integrador revisa la numeración en cada merge.

## Esperados nuevos para la auditoría v7 (H5)

- Tesorería después de los pagos: cobros **9.436.700** y proyectado **5.910.610** (714.000 menos que en la v6 por B34: los folios 201 y 202 van como "sin contabilizar").
- B33: toda factura nueva vence en emisión + 30 (`dueDateSource` = `PLAZO_LEGAL_30_DIAS`); las boletas del POS, al contado (`CONTADO`); una factura con su propio vencimiento lo conserva (`DOCUMENTO`).
- Escudo Financiero igual al proyectado de `/treasury`; sin datos, "sin datos suficientes" en vez de $0.
- `/sustainability` sin datos inventados (B18, pendiente de implementar).
- Panel, "Facturas pendientes" (H6): sale del backend (`/dashboard/finance/metrics`) y es el **saldo pendiente** de las ventas contabilizadas, descontados los pagos y sin los documentos sin asiento. Después de los pagos: 102, 103, 104, 105 y 106 = **5 por $9.436.700**, igual que los cobros de tesorería. Los folios 201 y 202 van aparte como sin contabilizar (2 por $714.000).
- `/payroll` para ACCOUNTANT: **"fuera de rol ✅"**, no pendiente (decisión del dueño). F39 se cierra solo para ADMIN y HR.

## Pendientes y orden de integración

Orden (actualizado el 2026-12-14): PR 69 (H1) ✅ → PR 72 (D1) ✅ → PR 73 (H6) ✅ → PR 70 (H2) ✅ → PR 81 (D4) ✅ → PR 77 (D3) ✅ → PR 85 (D9) ✅ → PR 74 (H3 backend) ✅ → PR 84 (H3 front) ✅ → PR 82 (D6) ✅ → PR 90 (D10) ✅ (secretos y seguridad; trae un test que exige que `MATRIZ-PERMISOS.md` coincida con `@PreAuthorize`) → PR 79 (D8, V24) ✅ → PR 76 (D5) ✅ → PR 91 (D11) ✅ → PR 100 (redacción de `pendiente.md`) ✅ → PR 101 (S1) ✅ → PR 102 (D12) ✅ → H5 (auditoría v7). De a un PR y con la E2E de `integracion` en verde entre cada uno.

Issues #39, #40, #41 y #42: corregidos en `integracion` (d30bb87 por el PR #53; 70bb7c8 y 0c0bfde por el PR #49), verificados con la E2E y cerrados el 2026-12-14 por decisión del dueño, con un comentario de evidencia en cada uno. #39 queda por confirmar con un CAF real en staging.

| Hilo | Rama | Estado | Qué |
|---|---|---|---|
| H2 | `fix/v6-front` | ✅ integrado | F31, F32, F34 a F43, más lo que dejó H1: traducir `PAYMENT_*`, `INSUFFICIENT_DATA`, `SII_TOKEN_MISSING` y `RATE_LIMITED`; mostrar "sin contabilizar" en `/treasury`; la tarjeta "Facturas pendientes" del panel pasó a H6 (H2 usará el dato del backend cuando H6 lo exponga); campos nuevos del Escudo y `dueDateSource`. |
| H3 | `feat/v6-pantallas-faltantes` (PR 74 backend) y `feat/v6-pantallas-faltantes-front` (PR 84) | ✅ integrado (PR 74 merge `8390a8c`, PR 84 merge `7b45710`) | Backend: reclasificación de 4299/5299, `GET /payroll/payslips` y `/accounting/reclassifications`; sin migraciones. Front (después de H2): alta de empleados (F39, solo ADMIN y HR), alta de activos fijos y pantalla de reclasificación. |
| D2 | `fix/dependencias-seguridad-back` (PR 75) | ✅ integrado (merge `b1e1465`) | H08 opción (b): Tika 3.2.2+ por constraint; H09: bcprov 1.78.1; C06. La opción (a), subir langchain4j, queda como deuda (H08-a en `DEUDA-TECNICA.md`). |
| D3 | `fix/errores-silenciosos` (PR 77) | ✅ integrado (merge `b98f864`) | B03 + F06, B06 + B07, F07, F08, A41 + A42, E02. |
| D9 | `fix/rcv-tipo-libro` (PR 85) | ✅ integrado (merge `8baba81`) | Las ventas sincronizadas del RCV se clasifican como compras (lo anotó D3): error contable que afecta el F29 y los libros. Zona `invoicing/listeners`; tests de venta y compra sincronizadas y corrección de los datos ya mal clasificados. |
| D8 | `fix/onboarding-certificado-firmante` (PR 79) | ✅ integrado (merge `cf870f2`) | El certificado es de una persona natural (representante o firmante), no de la sociedad: aceptar un .p12 de persona con RUT distinto al de la empresa, extraer el RUT del titular (A-8) y usarlo en RutEnvia; rechazos con código estable; revisar A36 (certificado global). Entra después de D2 y antes de D5. |
| D5 | `docs/staging-100` (PR 76) | ✅ integrado (merge `a7d463a`) | Pila de staging reproducible y `coordinacion/STAGING.md` (con `SII_CERTIFICATE_GLOBAL_FALLBACK=false` y el certificado del representante de D8). |
| D6 | `chore/front-deps-mayores` (PR 82) | ✅ integrado (merge `15ef84e`) | Dependencias mayores del front (H03, H04, H05); quita `ai@3` y `src/app/actions.tsx`. Entra justo después de H3 front, con rebase y E2E. |
| D10 | PR 90 | ✅ integrado (merge `6ee0689`) | Secretos y seguridad: redactar los valores de `pendiente.md`, listar dónde siguen en el historial y proponer la limpieza (sin ejecutarla); verificar C-3, C-4, C-6, A-1 a A-3; test que exige que `MATRIZ-PERMISOS.md` coincida con `@PreAuthorize`. Revocar y rotar las claves y pasar el repo a privado es tarea solo del dueño. Valores de `pendiente.md` redactados en el PR 100. No se reescribe el historial (decisión del dueño, 2026-12-14): el dueño rota las claves y pasa el repo a privado; una limpieza del historial, si se hace, será cuando no haya PR abiertos. |
| S1 | `fix/quitar-claves-pendiente` (PR 101) | ✅ integrado (merge `d496d63`, después del PR 100) | Reemplazar por `<redactada>` cada valor de clave versionado (`pendiente.md` y cualquier otro), sin reescribir el historial; `.gitleaks.toml` si no las detecta. |
| D12 | `feat/factura-desde-cotizacion` (PR 102) | ✅ integrado (merge `3100917`) | Factura desde cotización como borrador (precios netos heredados, DTE 33 o 34 según ítems y régimen, emisión por "Revisar y emitir") y simulador CORFO "no disponible". |
| D11 | PR 91 | ✅ integrado (merge `42dc4b8`) | Mocks y TODOs reales: quitar `create_mocks.py`, TODOs de contabilidad y SII, módulo de energía oculto de la navegación y documentado como deuda, B18 con "sin datos". Sin migración salvo aviso. |
| D7 | — | después | Rendimiento de tesorería (V5-01). |
| H4 | `test/evals-ia` | ❔ sin clave | El dueño agrega `GEMINI_API_KEY` al entorno si decide correr las evals; mientras no esté, queda "IA ❔ sin clave" y no bloquea nada. |
| H5 | `docs/auditoria-front-7` (PR 105) | ✅ integrado (merge `58168f8`); medido sobre `3100917` | Auditoría v7 con los esperados de arriba; MinIO en contenedor para `/documents`. |
| — | — | abierto | B18: simulador CORFO con parámetros reales del programa (decisión del dueño con fuente) y estado "sin datos". |
