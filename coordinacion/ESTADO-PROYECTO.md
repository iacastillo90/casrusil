# Estado del proyecto — SII-ERP AI (Casrusil)

Archivo de estado de la ronda v6 → v7. Se actualiza cada vez que se integra un PR en `integracion`.
Nadie toca `main`.

## Medición vigente (auditoría v6, `coordinacion/AUDITORIA-FRONT-6.md`)

| Rol | ✅ | 🟡 | ❌ | ❔ |
|---|---|---|---|---|
| ADMIN (43 páginas) | 35 (81,4%) | 4 | 0 | 4 |
| ACCOUNTANT, su menú (20) | 14 (70,0%) | 4 | 0 | 2 |
| SALES, su menú (7) | 6 (85,7%) | 1 | 0 | 0 |

Meta: el 100% de lo verificable, medido en la auditoría v7 (H5).

## PR integrados en esta ronda

| Fecha | PR | Hilo | Qué cierra |
|---|---|---|---|
| 2026-12-13 | [#69](https://github.com/iacastillo90/casrusil/pull/69) `fix/v6-backend` | H1 | B33 (vencimiento real al guardar + migración V19), B34 (tesorería solo con documentos contabilizados; los demás aparte como "sin contabilizar"), B32 (sobrepago con montos en CLP y `PAYMENT_EXCEEDS_BALANCE`), B30 (Escudo Financiero con la proyección real de `/treasury`), F35-back (errores con código estable y en español). B18 solo diagnosticado. CI del PR y E2E manual (run 49192807127) en verde sobre `10e1baf`. Merge `c8b940c`; E2E de `integracion` en verde (run 49193490714). |

## Decisiones del dueño (Iván)

- **2026-12-13 — B34:** la tesorería proyecta solo documentos con asiento. Los que no tienen asiento (p. ej. emitidos que el SII aún no acepta) se muestran aparte como "sin contabilizar" y no se suman al saldo. Es la misma regla de cuentas corrientes, del cierre y del registro de pagos.
- **2026-12-13 — B30/B18:** diagnóstico aprobado.
- **2026-12-13 — Pasaporte verde y ofertas del Escudo:** cambio aceptado. Sin registros de huella, el puntaje queda `SIN_DATOS` (antes daba 85 puntos y "Crédito Verde Pre-Aprobado"), y las ofertas ya no muestran tasas ni ahorros inventados.
- **2026-12-13 — V19:** el +30 de la migración es fijo, porque una migración no lee `app.cuentas.plazo-pago-dias`. Una factura antigua al contado con vencimiento igual a la emisión pasa a emisión + 30, porque con los datos antiguos no se distingue del valor por defecto.

## Esperados nuevos para la auditoría v7 (H5)

- Tesorería después de los pagos: cobros **9.436.700** y proyectado **5.910.610** (714.000 menos que en la v6 por B34: los folios 201 y 202 van como "sin contabilizar").
- B33: toda factura nueva vence en emisión + 30 (`dueDateSource` = `PLAZO_LEGAL_30_DIAS`); las boletas del POS, al contado (`CONTADO`); una factura con su propio vencimiento lo conserva (`DOCUMENTO`).
- Escudo Financiero igual al proyectado de `/treasury`; sin datos, "sin datos suficientes" en vez de $0.
- `/sustainability` sin datos inventados (B18, pendiente de implementar).

## Pendientes y orden de integración

Orden (actualizado por Iván, 2026-12-13): PR 69 (H1) ✅ → D1 → H6 → H2 → D4 → D3 → H3 backend → H3 front → D2 (con OK del dueño) → D5 → H5 (auditoría v7). De a un PR y con la E2E de `integracion` en verde entre cada uno.

| Hilo | Rama | Estado | Qué |
|---|---|---|---|
| H6 | `fix/proyeccion-ia` | por lanzar | `CashFlowProjectionService.projectCashFlow` sigue vacía y la usa `FinancialContextBuilder` (contexto de la IA): usar la proyección de `/treasury` con la regla de B34. |
| H2 | `fix/v6-front` | en curso | F31, F32, F34 a F43, más lo que dejó H1: traducir `PAYMENT_*`, `INSUFFICIENT_DATA`, `SII_TOKEN_MISSING` y `RATE_LIMITED`; mostrar "sin contabilizar" en `/treasury`; la tarjeta "Facturas pendientes" del panel pasó a H6 (H2 usará el dato del backend cuando H6 lo exponga); campos nuevos del Escudo y `dueDateSource`. |
| H3 | `feat/v6-pantallas-faltantes` | por lanzar | Backend: reclasificación de 4299/5299. Front (después de H2): alta de empleados (F39), alta de activos fijos y pantalla de reclasificación. |
| D1 | `chore/ci-e2e-y-dependabot` | por lanzar | La E2E también corre cuando un PR solo cambia el backend (en el PR 69 se la saltó el filtro de rutas); los jobs saltados no cuentan como verde; `dependabot.yml` (H10). |
| D2 | `fix/dependencias-seguridad-back` | por lanzar | H08 (Tika con XXE), H09 (bcprov 1.78.1), C06. Decisión del dueño antes del merge. |
| D3 | `fix/errores-silenciosos` | por lanzar | B03 + F06, B06 + B07, F07, F08, A41 + A42, E02. |
| D4 | `perf/consultas-compliance` | por lanzar | V5-02: alertas de acuse de recibo con una consulta acotada a 8 días. |
| D5 | `docs/staging-100` | por lanzar | Pila de staging reproducible y `coordinacion/STAGING.md`. |
| D6 / D7 | — | después | D6: dependencias mayores del front (cuando H2 esté integrado). D7: rendimiento de tesorería, V5-01 (cuando H6 esté integrado). |
| H4 | `test/evals-ia` | después de H6 | Solo si hay `GEMINI_API_KEY`; si no, "IA ❔ sin clave". |
| H5 | `docs/auditoria-front-7` | al final | Auditoría v7 con los esperados de arriba; MinIO en contenedor para `/documents`. |
| — | — | abierto | B18: simulador CORFO con parámetros reales del programa (decisión del dueño con fuente) y estado "sin datos". |
