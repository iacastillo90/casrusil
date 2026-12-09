# Auditoría funcional del front (v6): pagos, caja con tipos y cierre de lo pendiente de la v5

- **Rama:** `docs/auditoria-front-6`, desde `origin/integracion` en `a70415e` (merge del PR #66; entraron #62, #64, #65, #66 y #67 desde la v5).
- **Fecha:** 2026-12-08.
- **Tipo:** solo lectura. No se modificó código. Se agregan este archivo, las capturas de `coordinacion/auditoria-front-6/` y la copia actualizada de los scripts en `coordinacion/auditoria-front-6/scripts/`.
- **Método:** el mismo de la v5 (`coordinacion/AUDITORIA-FRONT-5.md`): los mismos datos de prueba con fechas en diciembre de 2026, los mismos resultados esperados calculados a mano, las 43 páginas como **ADMIN** y como **ACCOUNTANT**, y las páginas de ventas y facturación como **SALES**. Login real por el formulario en cada recorrido. Misma escala: ✅ conectada y correcta · 🟡 conectada pero con resultados incorrectos o acciones que fallan · ❌ datos fijos, éxito falso o engaño · ❔ no verificable (motivo).
- **Único cambio obligatorio en los datos:** el aporte a caja chica de 500.000 se registra con `"type": "TRASPASO_BANCO"` (decisión del contador). Todo lo demás es idéntico a la v5.

## Fugas entre empresas: ninguna (crítico)

No se encontró ninguna fuga. Se repitieron todas las pruebas de la v5 y se agregaron las de pagos, siempre con la sesión de la empresa B contra recursos de A:

| Prueba | Resultado |
|---|---|
| Factura de A abierta desde B (pantalla y API) | 404; la pantalla dice "Factura no encontrada · La factura solicitada no existe en tu empresa" |
| **Pagar desde B una factura de A** (`POST /accounting/ledger/partners/payments`, folio 102 pendiente y folio 101 ya pagado, con BANCO y con CAJA) | **404** "La factura no existe en tu empresa." en ambos casos |
| Movimientos de cuenta corriente de Cliente Uno (RUT de A) desde B | 200 `[]` |
| Orden de compra de A: leerla y recibirla desde B | 404 en ambas |
| Movimiento bancario de A: `/matches`, `/ignore` y `/reconcile` desde B | 404 en las tres |
| Empleado 1 de A desde B, y vincularlo a un usuario | 404 en ambas |
| POS, inventario, CAF, caja, bancos, órdenes y perfil tributario de B | Vacíos o 404; `GET /pos/products/search?query=SKU-001` desde B → 404 |
| F29, cuentas corrientes y tesorería de B (pantalla) | Solo su venta "SECRETO DE B" (neto 9.999.000, total 11.898.810) |

## Resultado en una tabla

| Rol | Páginas | ✅ | 🟡 | ❌ | ❔ | v5 (✅) | Cambio |
|---|---|---|---|---|---|---|---|
| ADMIN | 43 | **35 (81,4%)** | 4 | 0 | 4 | 31 (72,1%) | **+4 páginas** (+9,3 pts) |
| ACCOUNTANT, las 43 | 43 | **35 (81,4%)** | 4 | 0 | 4 | 32 (74,4%) | **+3 páginas** (+7,0 pts) |
| ACCOUNTANT, su menú (las 20 de la v4) | 20 | **14 (70,0%)** | 4 | 0 | 2 | 11 (55,0%) | +3 |
| SALES, su menú (ventas y facturación) | 7 | **6 (85,7%)** | 1 | 0 | 0 | 6 (85,7%) | = |

- `/accounting/tax-profile` sigue fuera de los porcentajes (como en la v5): ✅ para ADMIN y ACCOUNTANT, bloqueada con mensaje claro para SALES.
- **Ya no queda ninguna página ❌.** `/compliance` pasó de ❌ a ✅: las alertas son reales.
- **Subieron 4 páginas** para ADMIN (`/accounting/income`, `/accounting/partners`, `/compliance`, `/treasury`), **ninguna bajó** y 39 siguen igual.
- Todos los cálculos con el aporte como traspaso dan exacto contra el cálculo a mano: F29 1.019.900, F22 1.074.364 (62.500 menos que en la v5, el 12,5% de los 500.000 que dejaron de ser ingreso), estado de resultados, balance, cuentas corrientes, pagos, tesorería, OC con factura, nómina y libro diario.
- Lo que queda en 🟡 es poco y conocido: el Escudo Financiero del panel en $0 (B30), el PDF de la factura (F31), el simulador CORFO sin datos (B18), el libro de ventas con el nombre propio en los documentos emitidos (F41, nuevo) y la pestaña de conciliación de `/treasury` (F32).

---

## Pila usada

| Pieza | Valor |
|---|---|
| Backend | `bootJar` de `integracion` @ `a70415e`, `java --enable-preview`, perfil `dev`, puerto **8150**, `app.cors.allowed-origins=http://localhost:3150` |
| Base | PostgreSQL 16 local, puerto 55450, base **vacía** `siierp_audit6` creada por Flyway (**V1 a V18**, 19 migraciones, sin intervención) |
| Redis | Propio en 6450, configurado solo con `spring.data.redis.*` / `REDIS_HOST`: conecta |
| Front | `next dev -p 3150` con `BACKEND_INTERNAL_URL=http://localhost:8150` |
| Navegador | Chrome con Playwright (scripts de la v5 con los puertos de la v6 y el aporte como traspaso: `coordinacion/auditoria-front-6/scripts/`). Login por el formulario |
| Fuera de la pila | MinIO, SMTP, certificado y token SII, Fintoc, `GEMINI_API_KEY` y salida a mindicador.cl (bloqueada en este entorno) |

No se usó ningún otro puerto ni se tocó ningún proceso ajeno.

## Datos de prueba

Los mismos de la v5, en el mismo orden (`scripts/seed.mjs` y `scripts/datos/`):

- **Caja:** aporte de caja chica 500.000 **con `type: TRASPASO_BANCO`** (asiento Caja contra Banco); útiles de oficina −45.990 y movilización −12.500 sin tipo, igual que en la v5 (el backend los resuelve como EGRESO por el signo).
- **Saldo de banco:** el dataset no tiene saldo inicial de banco y **no se agregó uno**, para que la comparación con la v5 siga siendo válida. Por eso **Banco queda en −500.000** después del traspaso (y en −738.000 después de los pagos por banco). Es un efecto del dataset, no un error del sistema: la tesorería lo dice ("El saldo proyectado queda negativo el 2026-12-09…").
- Empleados por la API (`POST /payroll/employees`, RUT 15111111-4 y 16222222-8, mismos sueldos), Pedro vinculado al usuario USER.
- Perfil tributario creado por el contador en la pantalla (Pro Pyme general 14 D N°3, PPM 0,25%) antes de importar el folio 106, igual que en la v5.
- Lo agregado durante la prueba, igual que en la v5: venta importada folio 106 (neto 100.000) desde el modal de `/invoices`, dos boletas de honorarios (100.000 y 50.000) desde `/fees`, perfil de la empresa (giro, acteco, comuna) desde `/settings/company`, CAF 33 (201 a 210) desde `/sii/caf` y CAF 39 de prueba (1 a 10) por API, folio 201 emitido por el contador y 202 por ventas (neto 300.000 cada uno), venta POS de 2 × SKU-001 por ventas, orden de compra recibida 50 × SKU-001 a $2.800, nómina de diciembre, movimiento de caja (egreso 8.000) registrado por el contador, cartola CSV con 2 movimientos, lead y cotización por ventas.
- **Nuevo en la v6, para probar lo que entró:** factura de compra **5004** de Proveedor Sur (neto 140.000, IVA 26.600, total 166.600) importada después de recibir la OC; un **ingreso de caja sin tipo** de 30.000 por API (cliente anterior al campo `type`); **4 pagos desde la pantalla** (parcial y total de la venta 101 y de la compra 5001) y un **sobrepago** de la venta 102. La cartola tiene un abono de 500.000 y un cargo de 400.000, del mismo monto que los pagos parciales, para probar las sugerencias de conciliación.

### Resultados esperados (cálculo a mano) contra lo obtenido

Los montos se tomaron en el mismo orden de la v5: F22 antes del folio 106; F29, resultados y balance con el folio 106 y antes del POS. Las filas marcadas "después" se tomaron al final.

| Concepto | Esperado (a mano) | v5 | Obtenido v6 |
|---|---|---|---|
| F29: 538 / 520 / 089 / 503 | 1.696.700 / 722.000 / 974.700 / 8.930.000 | ✅ | ✅ idénticos: **el traspaso no toca el F29** |
| F29: PPM 062 y total | 0,25% × 8.930.000 = 22.325 · total 974.700 + 22.875 + 22.325 = **1.019.900** | ✅ | ✅ **1.019.900** (captura 01) |
| Libro diario | 12 asientos, debe = haber = **15.707.190** (el traspaso mueve 500.000 igual que antes, contra Banco en vez de una cuenta de ingreso) | ✅ | ✅ 12 asientos, 15.707.190, "Partida doble cuadrada" |
| Balance | Banco **−500.000** · Caja 441.510 · Clientes 10.626.700 · Existencias por clasificar 3.800.000 · IVA CF 722.000 = activos **15.090.210**; pasivos 6.218.700; patrimonio 8.930.000 − 58.490 = **8.871.510** | ✅ (con el aporte como ingreso) | ✅ exacto, cuadra (captura 03) |
| Estado de resultados | Ingresos operacionales 8.930.000 − costo 0 = bruta 8.930.000 − gastos 58.490 = operacional 8.871.510 + no operacionales **0** = **utilidad neta 8.871.510**; margen neto 8.871.510 / 8.930.000 = **99,3%** (< 100%) | 🟡 "9.371.510", margen 104,9% | ✅ cascada exacta y advertencia de costo de ventas visible; margen neto en pantalla **99,4%** (doble redondeo, F42, P3) (captura 02) |
| F22 | RLI = 8.830.000 − 58.490 = **8.771.510** × 12,5% = **1.096.439**; PPM 22.075; a pagar **1.074.364** | ✅ 1.136.864 (RLI con el aporte) | ✅ **1.074.364**, con la advertencia Pro Pyme (captura 15) |
| Cuentas corrientes (antes de pagar) | Cliente Uno 5.212.200 (vence 31-12) · Cliente Dos 5.414.500 (vence 02-01) · **Proveedor Sur 4.522.000 solo como proveedor** (vence 31-12) · vencido 0 | 🟡 proveedor como cliente | ✅ dos tablas, Proveedor Sur solo en "Proveedores con saldo por pagar", con su próximo vencimiento |
| Stock y valorización | 75 / 12 / 5 · 1.185.000 → POS (−2) → OC (+50 a 2.800) = SKU-001 **123**, costo promedio 2.918,70, valorización **1.319.000** | ✅ | ✅ exacto |
| OC recibida y luego su factura 5004 | Recepción: Existencias 140.000 / 210110 140.000. Factura: D 210110 140.000 + IVA CF 26.600 / H Proveedores 166.600. **Stock sigue en 123**, 210110 queda en **0**, Proveedor Sur sube solo **166.600** (a 4.688.600), existencias por clasificar sigue en 3.800.000 | n/a (factura iba a 110399) | ✅ exacto en los cuatro puntos |
| Caja sin tipo (30.000) | D Caja / H **4299 Ingresos por clasificar**; fuera de ingresos operacionales y del F29 (563 no cambia) | n/a | ✅ línea aparte "Ingresos por clasificar (pendientes de reclasificar) $30.000" y advertencia; F29 563 = 8.937.563 sin los 30.000 (captura 04) |
| Resultados y F29 después (POS, 5004, egreso 8.000, ingreso 30.000) | Ventas 8.937.563 · costo 6.000 · gastos 66.490 · operacional 8.865.073 · + 30.000 por clasificar = **8.895.073**; F29 538 1.698.137 · 520 748.600 · PPM 22.344 · total **994.756** | n/a | ✅ exactos |
| Pagos | Venta 101: 500.000 → saldo 690.000; 690.000 → saldo 0, **PAID**. Compra 5001: 400.000 → 1.028.000; 1.028.000 → 0, **PAID**. Sobrepago de 3.000.000 a la 102 (saldo 2.975.000) → error claro | n/a | ✅ exacto; 422 "El monto 3000000 supera el saldo pendiente de la factura (2975000.00)." mostrado en el modal (montos sin formato, B32) (capturas 06 a 08) |
| Cuentas corrientes (después de pagar) | Cliente Uno **4.022.200**, 3 documentos, próximo vencimiento 01-01-2027 · Proveedor Sur **3.260.600**, 3 documentos, próximo vencimiento 02-01-2027 | n/a | ✅ exacto; la 101 y la 5001 aparecen "Pagada" con saldo $0 y el botón deshabilitado (captura 09) |
| Tesorería (después de pagar) | Saldo Caja 472.510 + Banco −738.000 = **−265.490**; cobros 11.340.700 − 1.190.000 = **10.150.700**; pagos 4.688.600 − 1.428.000 = **3.260.600**; proyectado **6.624.610**; ningún documento vencido | 🟡 todo "vencido" | ✅ exacto, sin "vencidos", 10 documentos abiertos (captura 10) |
| Balance después | Activos 13.853.810 = pasivos 4.958.737 + patrimonio 8.895.073 | n/a | ✅ cuadra |
| Libro diario después | 21 asientos, debe = haber = 15.707.190 + 15.000 (POS) + 140.000 (OC) + 166.600 (5004) + 8.000 + 30.000 + 2.618.000 (pagos) = **18.684.790** | n/a | ✅ 21 asientos, 18.684.790 |
| Nómina | Pedro líquido **607.200**; Ana **1.140.624**; descuentos **421.291**; líquido **1.747.824** | ✅ | ✅ al peso; Previred descarga |

---

## Lo que entró desde la v5

| Pedido | Resultado | Evidencia |
|---|---|---|
| Estado de resultados: con el aporte como traspaso, la cascada cuadra y el margen neto (utilidad neta / ventas) queda bajo 100% | ✅ | Cascada de 7 líneas que suma: 8.930.000 − 0 − 58.490 + 0 = 8.871.510; margen neto 99,4% (real 99,3%, F42), etiqueta "Utilidad neta / ingresos operacionales"; advertencia del backend visible (captura 02). Al final, con POS y caja: 8.895.073, margen 99,5% (exacto) |
| Caja: un traspaso no toca resultados ni el F29 | ✅ | Ingresos no operacionales $0; F29 idéntico al de la v5; balance con Banco −500.000. En el listado de caja el movimiento dice "Traspaso desde el banco" |
| Caja: un ingreso sin tipo aparece en "Ingresos por clasificar" con advertencia | ✅ | Estado de resultados: línea "(+) Ingresos por clasificar (pendientes de reclasificar) $30.000" y aviso "Hay $30.000 en Ingresos por clasificar (4299): no se cuentan como ingresos operacionales…" (captura 04). En el listado de caja aparece como "Ingreso" |
| Cierre: advierte cada cuenta por clasificar con el monto formateado | ✅ | "0 bloqueos · 4 advertencias": "$3.800.000 en Existencias por clasificar (110399)", "**$66.490** en Gastos por clasificar (5299)", "**$30.000** en Ingresos por clasificar (4299)" y "Conciliación bancaria: **1 de 2 movimientos del período sin conciliar (por $400.000)**" (captura 05). B31 cerrado |
| Registro de pagos desde la pantalla (parcial y total, venta y compra) | ✅ | El contador abre la contraparte en `/accounting/partners`, "Registrar pago" por factura: modal con "Pago parcial / Pago total", monto, fecha y cuenta (Banco o Caja); resultado con saldo anterior, saldo pendiente y estado "Pendiente" o "Pagada" (capturas 06 y 07). La factura queda `PAID` en el backend |
| Sobrepago con error claro | ✅ (texto mejorable) | "El pago no se registró · El monto 3000000 supera el saldo pendiente de la factura (2975000.00)." (captura 08). Claro, pero con montos sin formato (B32) |
| Cuentas corrientes y tesorería reflejan los pagos | ✅ | Cliente Uno 4.022.200 y Proveedor Sur 3.260.600; tesorería descuenta 1.190.000 de cobros y 1.428.000 de pagos; panel "Facturas pendientes 7 por $10.150.700" |
| Cuentas corrientes: Proveedor Sur solo como proveedor, con su próximo vencimiento | ✅ | Tabla "Proveedores con saldo por pagar", columna "Proveedor", "Próximo vencimiento 31 de diciembre, 2026" (luego 02-01-2027). F29 de la v5 cerrado |
| Tesorería: ninguna factura del mes vencida si su plazo no pasó | ✅ | Ya no aparece "documentos por cobrar vencidos"; los cobros y pagos se ubican en su vencimiento (emisión + 30). B28 cerrado en la proyección |
| `/compliance`: solo alertas reales | ✅ | "Factura Electrónica folio 5001 de Proveedor Sur SA (79444444-7), emitida el 01-12-2026: el plazo para reclamarla vence mañana (09-12-2026)… Crítica" y folio 5002 "vence en 3 días (11-12-2026)… Advertencia" (captura 11). La 5003 (5 días) no aparece porque la alerta empieza a 3 días o menos. Tras pagar la 5001 su alerta desaparece (las facturas PAID no se alertan, por diseño). El "Cruce con el SII" dice "no disponible (falta la conexión con el SII: token o certificado)" en vez de "0 documentos". B27 cerrado |
| Compras con OC recibida: deuda y stock no se duplican | ✅ | Ver la tabla de esperados: stock 123 antes y después de la factura 5004, 210110 en 0, Proveedor Sur +166.600 |
| Libro de compras: RUT y nombre del proveedor en pantalla y en el PDF | ✅ | "Compra folio #5001 — 79444444-7 Proveedor Sur SA" en pantalla (captura 12) y en `purchases_report.pdf`. F30 cerrado. **Defecto nuevo en el libro de ventas** (F41) |
| Conciliación: el pago se encuentra en Banco | ✅ (extra) | "Sugerencias" del abono de 500.000 propone "Cobro factura N° 101 — Cliente Uno Ltda · $500.000 · Conciliar con este asiento"; al conciliar, "Movimiento conciliado con el asiento". El cargo de 400.000 propone el pago de la 5001 (captura 13) |

---

## Tabla por página

Columnas: estado v5 (ADMIN) → estado v6 por rol. **Tend.** compara ADMIN con la v5. "Fuera de rol ✅" = la página muestra "No tienes acceso a esta sección" con "Volver al panel".

| Ruta | v5 | ADMIN | ACCOUNTANT | SALES | Tend. | Qué se probó y qué dio (esperado vs obtenido) | Causa / archivo |
|---|---|---|---|---|---|---|---|
| `/` | ✅ | ✅ | ✅ | ✅ | = | Redirige a `/login`. Sigue: con sesión abierta muestra el login en vez del panel | front `app/page.tsx:4` (F37) |
| `/login` | ✅ | ✅ | ✅ | ✅ | = | Login por formulario de los 4 roles usados (ADMIN, ACCOUNTANT, SALES, USER) y de ADMIN de B | n/a |
| `/register` | ✅ | ✅ | ✅ | n/a | = | Registro por formulario → 200 y pasa a `/onboarding` | n/a |
| `/onboarding` | ❔ | ❔ | ❔ | ❔ | = | Pide razón social, giro, acteco y comuna; el paso del certificado necesita un .p12 real | n/a |
| `/dashboard` | 🟡 | 🟡 | 🟡 | ✅ | = | Ventas del mes 11.349.700 ✓ (incluye boleta POS 9.000), IVA débito 1.812.137 ✓, **Facturas pendientes 7 por $10.150.700** ✓ (descuenta la 101 pagada), ticket 1.261.078 ✓. Sigue: **Escudo Financiero "Saldo proyectado a 30 días $0 · Saludable"** mientras `/treasury` proyecta $6.624.610 | backend `FinancialShieldService.java:33-39` (B30) |
| `/invoices` | ✅ | ✅ | ✅ | ✅ | = | 13 documentos ✓; importación del folio 106 y de la compra 5004 desde el modal ("Se importaron 1 documentos."). Detalle: la 101 pagada sigue diciendo "Importado" y la boleta POS dice "**PAID**" en inglés | front `features/invoicing/services/invoice.service.ts:45-53` (F40) |
| `/invoices/[id]` | 🟡 | 🟡 | 🟡 | 🟡 | = | Asiento correcto; importado sin "Enviar al SII"; el contador envía el 201 y ve el error real del certificado. Sigue el PDF: "Total: **$$1.190.000**", "**Estado: PAID**" sin traducir y "Esta factura es un documento electrónico válido" en un importado de certificación. El estado de la pantalla no refleja el pago | front `features/invoicing/components/InvoicePDF.tsx:145-160,302,309` (F31); F40 |
| `/invoices/new` | ✅ | ✅ | ✅ | ✅ | = | Folio 201 (contador) y 202 (ventas): neto 300.000, IVA 57.000, total 357.000, un solo POST. Ventas ve el aviso de folios | n/a |
| `/accounting/ledger` | ✅ | ✅ | ✅ | fuera de rol ✅ | = | 12 asientos y 15.707.190 al inicio; 21 asientos y 18.684.790 al final; partida doble cuadrada. El traspaso aparece como "Aporte de caja chica $500.000" | n/a |
| `/accounting/f29` | ✅ | ✅ | ✅ | fuera de rol ✅ | = | Total 1.019.900 exacto con el traspaso; al final 994.756 exacto | n/a |
| `/accounting/balance` | ✅ | ✅ | ✅ | fuera de rol ✅ | = | Activos 15.090.210 = pasivos 6.218.700 + patrimonio 8.871.510, con "Banco Cuenta Corriente $-500.000" | n/a |
| `/accounting/income` | 🟡 | **✅** | **✅** | fuera de rol ✅ | ⬆ | Cascada completa que suma, margen neto bajo 100%, advertencias del backend, línea de ingresos por clasificar. Detalle: margen 99,4% en vez de 99,3% | front `app/(dashboard)/accounting/income/page.tsx:16` (F42, P3) |
| `/accounting/partners` | 🟡 | **✅** | **✅** | fuera de rol ✅ | ⬆ | Clientes y proveedores separados, próximo vencimiento, facturas por contraparte con saldo y "Registrar pago"; montos exactos antes y después de los pagos | Detalle del modal: F43 (P3) |
| `/accounting/audit` | ❔ | ❔ | ❔ | fuera de rol ✅ | = | 409 "SII Token not found. Authenticate first." (sin token SII; texto crudo en inglés) | backend (F35) |
| `/accounting/close` | ✅ | ✅ | ✅ | fuera de rol ✅ | = (mejoró por dentro) | 4 advertencias con montos formateados y la conciliación contada (1 de 2 sin conciliar, por $400.000). No se ejecutó el cierre (irreversible) | B31 cerrado |
| `/accounting/annual-close` | ✅ | ✅ | ✅ | fuera de rol ✅ | = | Sin perfil: botón "Crear perfil tributario"; con perfil: F22 exacto 1.074.364 | n/a |
| `/accounting/assets` | ✅ | ✅ | ✅ | fuera de rol ✅ | = | "Depreciación mensual calculada y guardada." Sigue sin alta de activos | n/a |
| `/accounting/tax-profile` | ✅ | ✅ | ✅ | fuera de rol ✅ | = | Creado desde la pantalla: `PUT` con `REGIME_14D3_PROPYME_GENERAL` y `ppmRate` 0.0025 desde "0,25" | n/a |
| `/banking` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | Transacción pendiente "Pago Proveedor Sur SA $-400.000" (la otra ya conciliada) | n/a |
| `/banking/reconciliation` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = (mejoró) | Cartola → "2 movimientos nuevos"; "Sugerencias" ahora encuentra los asientos de pago y concilia | n/a |
| `/compliance` | ❌ | **✅** | **✅** | fuera de rol ✅ | ⬆⬆ | Solo alertas reales del plazo de 8 días con folio, proveedor, RUT y fecha; sin textos fijos; cruce SII honesto ("no disponible") | B27 cerrado |
| `/crm/leads` | ✅ | ✅ | fuera de rol ✅ | ✅ | = | Ventas creó el lead "Cliente Tres SpA" ("Lead creado") | n/a |
| `/crm/quotes` | ✅ | ✅ | fuera de rol ✅ | ✅ | = | Ventas creó la cotización 2 × 150.000 = $300.000 en borrador | n/a |
| `/documents` | ❔ | ❔ | ❔ | fuera de rol ✅ | = | Lista vacía; la subida necesita MinIO | n/a |
| `/employee` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | ADMIN sin ficha: "Tu usuario no está vinculado…". USER vinculado a Pedro: liquidación de $607.200. Sigue el texto "Liquidación - Período ID 1" | front texto (F35) |
| `/energy` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | Vacío y coherente | n/a |
| `/fees` | ✅ | ✅ | ✅ | fuera de rol ✅ | = | "Se importaron 2 boletas."; retención 15.250 y 7.625. Estado "VALID" en inglés | front texto (F35) |
| `/fleet` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | 0 vehículos | n/a |
| `/inventory` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | Valorización 1.319.000; SKU-001 123 a $2.919 | n/a |
| `/mrp` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | Sin órdenes | n/a |
| `/payroll` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | Abrir período (UF 39.731,79 / UTM 69.751), calcular: exacto; Previred descarga. Sigue: al volver no muestra la nómina calculada; sin alta de empleados | front (F36, F39) |
| `/pos` | ✅ | ✅ | fuera de rol ✅ | ✅ | = | Ventas cobró 2 × Resma: boleta, stock 73 y asiento con costo 6.000 | n/a |
| `/procurement` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | Crear, enviar y recibir ("El stock de los productos y la cuenta por pagar quedaron registrados.") (captura 16) | n/a |
| `/projects` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | Vacía | n/a |
| `/reports` | 🟡 | 🟡 | 🟡 | fuera de rol ✅ | = (cambió la causa) | Libro de compras ✅ con RUT y nombre del proveedor en pantalla y PDF (F30 cerrado). **Nuevo:** en el libro de ventas los documentos emitidos por el sistema (201, 202 y la boleta) muestran "78666666-5 **Comercial Andes SpA**" (la propia empresa) en vez de "Cliente Tres SpA", en pantalla y en el PDF | front `features/reports/hooks/useReports.ts:33` (F41) |
| `/settings` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | Perfil completo, sin aviso | n/a |
| `/settings/company` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | "Perfil de empresa actualizado correctamente", `profileComplete: true` | n/a |
| `/sii` | ✅ | ✅ | ✅ | fuera de rol ✅ | = | Tras el intento fallido: "El último intento de sincronización falló · No se pudo enviar el DTE 201: Failed to load PKCS12…" y SII/DTE "Sin sincronización exitosa registrada" | n/a |
| `/sii/audit` | ❔ | ❔ | ❔ | fuera de rol ✅ | = | 409 sin token SII | n/a |
| `/sii/caf` | ✅ | ✅ | ✅ | fuera de rol ✅ | = | CAF 33 cargado en pantalla ("Se han cargado los folios desde el 201 al 210"); tras emitir, actual 203 y 8 disponibles. "POR_AGOTARSE" sin traducir | front texto (F35) |
| `/sustainability` | 🟡 | 🟡 | fuera de rol ✅ | fuera de rol ✅ | = | Eco-Score "Sin datos suficientes" ✓. Sigue el simulador CORFO "**Silver, 5% de rebaja fiscal**" sin datos ambientales | backend B18 |
| `/treasury` | 🟡 | **✅** | 🟡 | fuera de rol ✅ | ⬆ (ADMIN) | Proyección exacta antes y después de los pagos, sin vencidos falsos; tipos de movimiento en el listado y en el formulario ("Traspaso desde el banco", "Depósito de caja en el banco", "Ingreso", "Egreso", con su efecto contable explicado). ACCOUNTANT: la pestaña "Conciliación Bancaria" sigue con el 403 crudo en inglés (captura 14). Para ambos, esa pestaña dice que la importación de cartolas "está pendiente de definición de formato" (ya existe en `/banking/reconciliation`) | front `features/treasury/components/BankStatementUpload.tsx:40`, `ReconciliationInterface.tsx:87` (F32); F38 |
| `/wms` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | Sin tareas | n/a |
| `/portal` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | Lista vacía | n/a |

**IA:** ❔. No hay `GEMINI_API_KEY` en el entorno, así que no se corrieron las 5 preguntas de `coordinacion/evals-ia/casos.md`. El análisis de IA del estado de resultados dice "Resumen de IA no disponible temporalmente." (sin error crudo).

---

## Qué subió, qué bajó, qué sigue igual (ADMIN)

**Subieron (4):** `/accounting/income` (🟡→✅), `/accounting/partners` (🟡→✅), `/compliance` (❌→✅), `/treasury` (🟡→✅).

**Bajó:** ninguna.

**Siguen igual (39):** 31 ✅, 4 🟡 (`/dashboard`, `/invoices/[id]`, `/reports`, `/sustainability`) y 4 ❔. En `/reports` cambió la causa: el libro de compras quedó bien y apareció el defecto del nombre en el libro de ventas. `/accounting/close` y `/banking/reconciliation` mejoraron por dentro (montos formateados, conciliación contada, sugerencias con los pagos).

## El contador, en concreto

Ya puede, de punta a punta y sin API: crear el perfil tributario, ver el F29 y el F22 exactos, ver un estado de resultados que cuadra, separar clientes de proveedores con sus vencimientos, **registrar cobros y pagos parciales o totales** y ver cómo bajan las cuentas corrientes y la proyección, registrar movimientos de caja con su tipo, ver las alertas reales de plazo de reclamo y auditar el cierre con advertencias formateadas.

Lo que todavía no le sirve:
1. **La pestaña "Conciliación Bancaria" de `/treasury`** con el 403 crudo y un texto que dice que la importación de cartolas no existe (F32).
2. **El estado de la factura no dice "Pagada"** en `/invoices` ni en el detalle, aunque cuentas corrientes sí (F40).
3. **Libro de ventas con el nombre de la propia empresa** en los documentos emitidos (F41).
4. Ingresos y gastos por clasificar: el sistema avisa bien, pero la reclasificación solo se puede hacer con un asiento manual.

---

## Errores de FRONT

Estado de los de la v5:

| # v5 | Estado v6 | Nota |
|---|---|---|
| F28 Estado de resultados que no cuadra | ✅ cerrado | Queda un detalle de redondeo (F42) |
| F29 Cuentas corrientes sin separar | ✅ cerrado | |
| F30 Libro de compras con el RUT propio | ✅ cerrado | Pantalla y PDF |
| F31 PDF de factura ("$$", estado, "válido") | ❌ abierto | Ahora dice "Estado: PAID" |
| F32 Pestaña de conciliación de `/treasury` | ❌ abierto | |
| F34 Título "Dashboard" en todas las páginas | ❌ abierto | |
| F35 Textos sin traducir | ❌ abierto | Se suma "PAID" (F40) |
| F36 `/payroll` no muestra la nómina calculada al volver | ❌ abierto | |
| F37 `/` con sesión muestra el login | ❌ abierto | |
| F38 Saldo de caja que no cambia hasta recargar | ❌ abierto | Tras el egreso de 8.000 el saldo siguió en −19.490; se corrige al recargar |
| F39 Sin alta de empleados en pantalla | ❌ abierto | |
| F21 Cookie viva con store vacío | ❔ no re-probado | |

Nuevos:

| # | Prioridad | Error | Archivo:línea |
|---|---|---|---|
| F40 | P2 | El estado que muestra una factura ignora el pago: la 101 pagada sigue "Importado" en `/invoices`, en el detalle y en el panel; la boleta del POS (status `PAID`) muestra "PAID" en inglés porque `StatusBadge` no conoce ese estado | `features/invoicing/services/invoice.service.ts:45-53`; `components/shared/StatusBadge.tsx:20-29` |
| F41 | P2 | Libro de ventas (pantalla y PDF): para los documentos emitidos por el sistema usa `businessName`, que en una venta emitida es la razón social del emisor: "78666666-5 Comercial Andes SpA" en vez de "Cliente Tres SpA" (el backend entrega `receiverName`) | `features/reports/hooks/useReports.ts:33` |
| F42 | P3 | Márgenes con doble redondeo: el backend manda 99,35 (ya redondeado de 99,345) y la pantalla lo vuelve a redondear a un decimal: "99,4%" en vez de 99,3% | `app/(dashboard)/accounting/income/page.tsx:16` |
| F43 | P3 | Modal de pago: tras registrar el pago el subtítulo sigue diciendo "saldo pendiente $1.190.000" (el anterior) junto al resultado con el saldo nuevo; el front no impide un monto mayor que el saldo (lo rechaza el backend) | `features/accounting/components/partner-payment.tsx:228` |

## Errores de BACKEND

Estado de los de la v5: **cerrados** B27 (alerta fija de `/compliance`), B28 (vencimientos de tesorería), B31 (montos sin formato y conciliación no contada en el cierre); los pedidos de B2 de la v5 (factura con OC contra 210110, flujo de pagos y cierre que cuenta los movimientos sin conciliar) quedaron cubiertos por #62 y #64. **Parcial:** B4 (el POS ya registra costo de ventas; las compras siguen en existencias por clasificar y el backend lo advierte). **Abiertos:** B18 (simulador CORFO "Silver 5%" sin datos), B30 (Escudo Financiero con `projectedBalance30Days` 0). **No re-probado:** B29 (POS sin giro → 500), porque el giro se completó antes de la venta, igual que en el orden de la v5.

Nuevos:

| # | Prioridad | Error | Archivo:línea |
|---|---|---|---|
| B32 | P3 | El error de sobrepago sale con montos sin formato: "El monto 3000000 supera el saldo pendiente de la factura (2975000.00)." | `modules/accounting/application/service/PartnerPaymentService.java:97-98` |
| B33 | P3 | `Invoice` sigue guardando y devolviendo `dueDate` = fecha de emisión cuando no viene (la respuesta de `POST /invoices` trae `"dueDate":"2026-12-08"`). La tesorería y las cuentas corrientes ya lo corrigen al leer (`InvoiceDueDatePolicy`), pero cualquier otro consumidor del campo verá el documento vencido el mismo día | `modules/invoicing/domain/model/Invoice.java:121` |
| B34 | P3 | La tesorería cuenta como cobros esperados los folios 201 y 202 (714.000), que no tienen asiento porque el SII aún no los acepta, mientras cuentas corrientes no los incluye: los dos totales de "por cobrar" difieren en ese monto | `modules/treasury/application/service/TreasuryAiPredictorServiceImpl.java` |

---

## Capturas

`coordinacion/auditoria-front-6/`:

| Archivo | Muestra |
|---|---|
| `01-f29-1019900.png` | F29 con el traspaso: total 1.019.900, igual que la v5 |
| `02-estado-resultados-traspaso.png` | Cascada que cuadra: utilidad neta 8.871.510, no operacionales $0, margen neto 99,4% |
| `03-balance-banco-negativo.png` | Balance con "Banco Cuenta Corriente $-500.000" (sin saldo inicial de banco en el dataset) |
| `04-estado-resultados-ingresos-por-clasificar.png` | Línea y advertencia de "Ingresos por clasificar $30.000" |
| `05-cierre-advertencias-formateadas.png` | "0 bloqueos · 4 advertencias" con $66.490, $30.000 y 1 de 2 movimientos sin conciliar |
| `06-pago-parcial-venta.png` | Cobro parcial de 500.000 de la 101: saldo 690.000, "Pendiente" |
| `07-pago-total-compra-pagada.png` | Pago total de la 5001: saldo $0, "Pagada" |
| `08-sobrepago-error.png` | "El pago no se registró · El monto 3000000 supera el saldo pendiente…" |
| `09-cuentas-corrientes-tras-pagos.png` | Clientes y proveedores separados, facturas pagadas con saldo $0 |
| `10-tesoreria-tras-pagos.png` | Proyección con los pagos descontados y sin vencidos |
| `11-compliance-alertas-reales.png` | Alertas de plazo de reclamo de los folios 5001 y 5002 |
| `12-libro-compras-rut-proveedor.png` | Libro de compras con "79444444-7 Proveedor Sur SA" |
| `13-conciliacion-sugerencia-pago.png` | "Sugerencias" que propone el asiento de pago de la 5001 |
| `14-contador-tesoreria-conciliacion-403.png` | Contador: 403 crudo en la pestaña de conciliación de `/treasury` |
| `15-f22-con-traspaso.png` | F22 1.074.364 con perfil creado en pantalla |
| `16-orden-recibida.png` | Orden de compra recibida |

## Scripts

`coordinacion/auditoria-front-6/scripts/`: los de la v5 con los puertos de la v6 (8150, 3150, 6450, 55450) y `seed.mjs` con el aporte como `TRASPASO_BANCO`. `datos/` tiene los CSV usados durante la prueba (folio 106, compra 5004, honorarios y cartola). `start-back.sh` solo trae valores de desarrollo y claves inválidas a propósito (`GEMINI_API_KEY=invalid-audit-key`); no hay ninguna clave real.

## Límites de esta auditoría

- PostgreSQL 16 en vez de 15 (igual que la v4 y la v5). Flyway corrió completo sin intervención.
- Sin MinIO, SMTP, certificado ni token SII, Fintoc, clave de IA ni salida a mindicador.cl: lo que depende de ellos queda ❔ o se probó su respaldo.
- Sin saldo inicial de banco (decisión explicada en "Datos de prueba"): Banco queda negativo.
- El ingreso sin tipo se registró por API, porque la pantalla siempre manda un tipo (es el caso de un cliente anterior al campo).
- Los CSV de prueba se guardaron en UTF-8 y el backend los lee como ISO-8859-1 (como los entrega el SII): por eso una boleta muestra "DiseÃ±adora Dos". Es un efecto del archivo de prueba, no un error.
- Los avisos que duran pocos segundos (por ejemplo "Venta registrada · Boleta N° 1" del POS) no siempre quedaron en las capturas; se verificó la respuesta de la API.
- No se ejecutaron acciones irreversibles (cerrar período, cerrar año).
