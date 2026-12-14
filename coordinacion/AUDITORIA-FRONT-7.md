# Auditoría funcional del front (v7): cierre de la ronda v6 → v7

- **Rama:** `docs/auditoria-front-7`, desde `origin/integracion` en **`3100917`** (merge del PR #102, D12). Desde la v6 entraron H1, H2, H3 (backend y front), H6, D1 a D6, D8 a D12 y S1 (PR #69 a #102).
- **Fecha:** 2026-12-14.
- **Tipo:** solo lectura. No se cambió código. Este archivo, las capturas y los scripts van en `coordinacion/auditoria-front-7/`.
- **Método:** el de la v6 (`coordinacion/AUDITORIA-FRONT-6.md`), con los mismos datos, el mismo orden y los mismos resultados esperados calculados a mano. Se recorrieron las páginas como **ADMIN**, **ACCOUNTANT** y **SALES**, con login real por el formulario. El aporte a caja chica va como `TRASPASO_BANCO`. Escala: ✅ conectada y correcta · 🟡 conectada pero con un resultado incorrecto o una acción que falla · ❌ datos fijos, éxito falso o engaño · ❔ no verificable (con el motivo).
- **Lo nuevo de la v7:** se verificaron los esperados que cambiaron con B33 y B34, el Escudo Financiero, las pantallas de H3 (alta de empleados, nómina por período, reclasificación de 4299/5299, alta de activos fijos) y el borrador de factura desde una cotización (D12). `/documents` se verificó con MinIO en un contenedor. Se repitieron las pruebas de fugas y se agregaron las de pagos, reclasificación, empleados, activos, documentos, borradores y cotizaciones.

## Fugas entre empresas: ninguna (crítico)

No se encontró ninguna fuga. Se hicieron **44 pruebas** con la sesión del ADMIN de la empresa B contra recursos de A, y las 44 salieron bien. El detalle está en `auditoria-front-7/fugas-resultado.txt` y el script en `auditoria-front-7/scripts/fugas.mjs`.

| Prueba (sesión de B contra A) | Resultado |
|---|---|
| Factura 101 de A: detalle, asiento e historial (API) | 404 en los tres. En pantalla: "Factura no encontrada · La factura solicitada no existe en tu empresa" |
| **Pagar desde B la factura 102 de A** (pendiente, BANCO) y la **101** (pagada, CAJA) | **404** "La factura no existe en tu empresa." |
| Enviar al SII el DTE 201 de A | 404 |
| Movimientos de Cliente Uno (RUT de A) desde B | 200 `[]` |
| Orden de compra de A: leerla y recibirla | 404 |
| Movimiento bancario de A: sugerencias, ignorar y conciliar | 404 |
| **Empleado 1 de A:** leerlo, editarlo y vincularlo a un usuario | 404 |
| **Reclasificar un movimiento 5299 de A** y revertir usando un asiento de A | **404** "El asiento … no existe en la empresa" |
| Activo fijo de A; analizar un documento de A (`/dms/{id}/analyze`) | 404 |
| **Borrador de factura de A (D12):** leerlo y descartarlo; aceptar la cotización de A | 404 |
| POS: `GET /pos/products/search?query=SKU-001` | 404 |
| Listas de B: facturas, borradores, libro diario, cuentas corrientes, caja, bancos, CAF, inventario, empleados, liquidaciones, reclasificaciones pendientes, activos, documentos, leads, cotizaciones, usuarios, perfil tributario, panel, Escudo y proyección | Solo datos de B (su venta "SECRETO DE B", neto 9.999.000) o vacías. Ningún folio, RUT, nombre ni monto de A |

## Resultado en una tabla

Las 43 páginas de la v6 (`/accounting/tax-profile` sigue fuera del porcentaje, como en la v5 y la v6). La página nueva, **`/accounting/reclassification`**, se cuenta aparte para que la comparación con la v6 siga siendo válida.

| Rol | Páginas | ✅ | 🟡 | ❌ | ❔ | v6 (✅) | Cambio |
|---|---|---|---|---|---|---|---|
| ADMIN | 43 | **39 (90,7%)** | 1 | 0 | 3 | 35 (81,4%) | **+4** (+9,3 pts) |
| ACCOUNTANT, las 43 | 43 | **39 (90,7%)** | 1 | 0 | 3 | 35 (81,4%) | **+4** |
| ACCOUNTANT, su menú (las 20 de la v4) | 20 | **18 (90,0%)** | 1 | 0 | 1 | 14 (70,0%) | **+4** |
| SALES, su menú (ventas y facturación) | 7 | **6 (85,7%)** | 1 | 0 | 0 | 6 (85,7%) | = (cambió la causa) |
| **Verificables solo en staging** | 3 | — | — | — | 3 | 4 | `/documents` salió de este grupo |

**Sobre lo verificable** (sin las 3 páginas que necesitan certificado y token SII reales): ADMIN **39 de 40 (97,5%)**, ACCOUNTANT en su menú **18 de 19 (94,7%)** y SALES **6 de 7 (85,7%)**. En las tres, lo que falta para llegar al 100% es **una sola página, el panel**, por un defecto menor del front (F44).

- **Ninguna página ❌ y ninguna bajó** respecto de la v6.
- **Subieron 4 páginas** para ADMIN: `/invoices/[id]` (F31), `/reports` (F41), `/sustainability` (B18) y `/documents` (❔ → ✅ con MinIO). `/` seguía ✅ y ahora además redirige al panel con sesión (F37). Para el contador suben `/invoices/[id]`, `/reports`, `/documents` y `/treasury` (F32).
- **`/dashboard` sigue 🟡, por otra causa.** El Escudo Financiero ya coincide con `/treasury` (B30 cerrado). Lo que queda es la tarjeta "Facturas recientes", que muestra la propia empresa como contraparte de las compras (F44, P3, una línea de código).
- **Página nueva `/accounting/reclassification`: ✅** para ADMIN y ACCOUNTANT y fuera de rol ✅ para SALES. Con ella, ADMIN queda en **40 de 44 (90,9%)**.
- **Verificables solo en staging (❔):** `/onboarding`, `/accounting/audit` y `/sii/audit`. Necesitan un `.p12` real y el token del SII (`coordinacion/STAGING.md`). Hoy las dos auditorías responden 409 `SII_TOKEN_MISSING` con un mensaje en español, sin error crudo.
- **`/payroll` para ACCOUNTANT:** fuera de rol ✅, por decisión del dueño, como en la v6.
- **Cálculos:** los esperados a mano dan **exactos**, también los nuevos: tesorería con cobros de 9.436.700 y proyectado de 5.910.610, Escudo igual a tesorería y panel con "Facturas pendientes 5 por $9.436.700 · aparte, 2 sin contabilizar por $714.000".

---

## Pila usada

| Pieza | Valor |
|---|---|
| Backend | `bootJar` de `integracion` @ `3100917`, `java --enable-preview`, perfil `dev`, puerto **8190**, `SII_CERTIFICATE_GLOBAL_FALLBACK=false` |
| Base | **PostgreSQL 16 con pgvector** (`pgvector/pgvector:pg16`) en un contenedor, puerto 55490. Base **vacía** `siierp_audit7`, creada por Flyway (**V1 a V25**, 26 migraciones, sin intervención) |
| Redis | `redis:7-alpine` en un contenedor, puerto 6490 |
| MinIO | `chainguard/minio` en un contenedor, puerto 9190 (API) y 9191 (consola). El backend creó el bucket `sii-erp-documents` |
| Front | `next dev -p 3190` con `BACKEND_INTERNAL_URL=http://localhost:8190` |
| Navegador | Chromium con Playwright y login por el formulario (`scripts/uilogin.mjs`) |
| Claves | Contraseñas de Postgres y MinIO, `APP_CRYPTO_KEY` y `JWT_SECRET` generadas con `openssl rand` en un archivo fuera del repo. Las de IA son inválidas a propósito. Ningún valor está en el repo |
| Fuera de la pila | SMTP, certificado y token SII, Fintoc, `GEMINI_API_KEY`, y la salida a mindicador.cl (bloqueada en este entorno: el encabezado dice "Indicadores no disponibles" y la nómina usa UF 39.731,79 y UTM 69.751 guardadas) |

Docker funcionó dentro del contenedor del hilo (`dockerd`). No se usó ningún otro puerto ni se tocó ningún proceso ajeno.

## Datos de prueba y orden

Son los de la v6, en el mismo orden. Están en `scripts/seed.mjs`, `scripts/escenario.sh` y `scripts/escenario-final.sh`. Las diferencias son tres:

1. **Empleados por la pantalla** (F39), como ADMIN, con los mismos RUT y sueldos (Pedro Rojas 15111111-4, $600.000; Ana Soto 16222222-8, $1.200.000; AFP Capital, Fonasa, indefinido). En la v6 se crearon por la API. Pedro se vinculó al usuario USER por la API (`PUT /payroll/employees/1/user`), igual que en la v6.
2. **El CAF 39 se cargó por la pantalla**, no por la API. Resultado idéntico.
3. **La cotización se aprobó (D12)**, lo que creó el borrador de factura. **El borrador no se emitió**, para no consumir el folio 203 ni cambiar los esperados de la v6. También se agregaron, al final y después de medir, la reclasificación de 4299 y de una partida de 5299, el alta de un activo fijo y la subida de un documento.

**Fechas:** las facturas del RCV, la caja, los pagos y la cartola usan las mismas fechas de diciembre de la v6. Lo que se crea por pantalla (folios 201 y 202, POS, OC) queda con la fecha real de la prueba, el **14-12-2026** (en la v6 fue el 08-12). Esto no cambia ningún monto. Sí cambia dos cosas que dependen del día: los vencimientos de 201 y 202 (13-01-2027) y las alertas de plazo de reclamo de `/compliance` (ver la tabla por página).

### Caso contable de control: RCV y F29, calculados a mano

| Documento | Neto | IVA | Total |
|---|---|---|---|
| Ventas RCV 101 a 105 | 8.830.000 | 1.677.700 | 10.507.700 |
| + venta 106 (importada en pantalla) | 100.000 | 19.000 | 119.000 |
| **Ventas del período** | **8.930.000** | **1.696.700** | |
| Compras RCV 5001 a 5003 | 3.800.000 | **722.000** | 6.522.000 |
| Honorarios 11 y 12 | bruto 150.000 | retención 15,25% = **22.875** | |

F29 = 1.696.700 − 722.000 = **974.700** + retención 22.875 + PPM 0,25% × 8.930.000 = 22.325 → **1.019.900**. La pantalla dio **$1.019.900**, con los códigos 538, 503, 520, 089, 151, 563 y 062 exactos (captura 03).

Al final (POS 9.000 con IVA 1.437 y compra 5004 con IVA 26.600): 538 = 1.698.137, 520 = 748.600, 089 = 949.537, PPM = 0,25% × 8.937.563 = 22.344, total **994.756**. La pantalla dio **$994.756** (captura 04).

### Resultados esperados (a mano) contra lo obtenido

| Concepto | Esperado (a mano) | v6 | Obtenido v7 |
|---|---|---|---|
| F22 (antes del folio 106) | RLI 8.830.000 − 58.490 = 8.771.510 × 12,5% = 1.096.439; PPM 22.075; **a pagar 1.074.364** | ✅ | ✅ **1.074.364**, con la advertencia Pro Pyme (captura 05) |
| F29 con 106 y honorarios | **1.019.900** | ✅ | ✅ exacto (captura 03) |
| Libro diario | 12 asientos, debe = haber = **15.707.190** | ✅ | ✅ "Partida doble cuadrada" |
| Balance | Banco −500.000 · Caja 441.510 · Clientes 10.626.700 · Existencias por clasificar 3.800.000 · IVA CF 722.000 = **15.090.210** = pasivos 6.218.700 + patrimonio 8.871.510 | ✅ | ✅ exacto |
| Estado de resultados | Utilidad neta **8.871.510**; margen neto 8.871.510 / 8.930.000 = **99,3%** | ✅ con margen 99,4% (F42) | ✅ **99,3%**: F42 cerrado |
| **B33: vencimientos guardados** | Factura nueva o importada: emisión + 30 con `PLAZO_LEGAL_30_DIAS`. Boleta del POS: `CONTADO` | n/a | 🟡 **12 de 13**. Facturas 101 a 106, 201, 202 y 5001 a 5004: emisión + 30 y `PLAZO_LEGAL_30_DIAS`, también en pantalla ("Plazo legal 30 días"). **La boleta POS nueva quedó con emisión + 30 y `PLAZO_LEGAL_30_DIAS`, no con `CONTADO`** (B35). No afecta montos: la boleta está pagada |
| Stock y OC | SKU-001 **123** a costo promedio 2.918,70; valorización **1.319.000**; la 5004 no duplica stock ni deuda | ✅ | ✅ exacto |
| Nómina | Pedro **607.200**; Ana **1.140.624**; descuentos **421.291**; líquido **1.747.824** | ✅ | ✅ al peso, ahora con los empleados creados por pantalla (captura 17) |
| Pagos | 101: 500.000 → saldo 690.000; 690.000 → **Pagada**. 5001: 400.000 → 1.028.000; 1.028.000 → **Pagada**. Sobrepago de 3.000.000 a la 102 (saldo 2.975.000) | ✅ (montos sin formato, B32) | ✅ exacto (capturas 08 y 09). **El modal impide el sobrepago**: "El monto ($3.000.000) supera el saldo pendiente de la factura ($2.975.000)" y deshabilita el botón (captura 10). La API responde 422 `PAYMENT_EXCEEDS_BALANCE` "El monto $3.000.000 supera el saldo pendiente de la factura ($2.975.000)." B32 y F43 cerrados |
| Cuentas corrientes después de pagar | Cliente Uno **4.022.200**, 3 documentos, vence 01-01-2027 · Cliente Dos 5.414.500 · Proveedor Sur **3.260.600**, 3 documentos, vence 02-01-2027 | ✅ | ✅ exacto (captura 11) |
| **Tesorería después de pagar (B34)** | Saldo Caja 472.510 + Banco −738.000 = **−265.490**; cobros = 102 a 106 = **9.436.700**; pagos = 5002 + 5003 + 5004 = **3.260.600**; proyectado −265.490 + 9.436.700 − 3.260.600 = **5.910.610**; 201 y 202 **aparte, sin contabilizar: 2 por $714.000** | 10.150.700 / 6.624.610 (con 201 y 202) | ✅ **exacto**: "Cobros esperados $9.436.700", "Saldo proyectado a 30 días $5.910.610", "Documentos sin contabilizar (no se suman al saldo): 2 documentos. Por cobrar $714.000" (captura 02) |
| **Escudo Financiero (B30)** | Igual al proyectado de `/treasury` | 🟡 $0 | ✅ **$5.910.610**, con "igual que en Tesorería", saldo actual −265.490, mínimo −265.490 y el riesgo "queda negativo el 15-12-2026" con severidad "Alta". La API trae `dataAvailable: true` (captura 01) |
| **Panel, "Facturas pendientes" (H6)** | **5 por $9.436.700**; aparte, 2 sin contabilizar por $714.000 | 7 por $10.150.700 | ✅ exacto, en pantalla y en `/dashboard/finance/metrics` (`pendingCount 5`, `pendingTotal 9436700`, `unpostedCount 2`, `unpostedTotal 714000`) |
| Resultados y F29 al final | Ventas 8.937.563 · costo 6.000 · gastos 66.490 · + 30.000 por clasificar = **8.895.073**; F29 **994.756** | ✅ | ✅ exacto (capturas 04 y 06) |
| Balance al final | Activos **13.853.810** = pasivos 4.958.737 + patrimonio 8.895.073 | ✅ | ✅ cuadra. Ahora muestra "Mercaderías $134.000" (140.000 de la OC − 6.000 del costo POS) y "Facturas por Recibir $0" (captura 07) |
| Libro diario al final | 21 asientos; **18.684.790** | ✅ | ✅ 21 asientos, 18.684.790 |
| Conciliación | El abono de 500.000 sugiere "Cobro factura N° 101"; al conciliarlo queda 1 de 2 sin conciliar (por $400.000) | ✅ | ✅ (capturas 12 y 13) |
| Caja: saldo sin recargar (F38) | Antes del egreso −49.490, después −57.490 | 🟡 | ✅ cambió en la misma pantalla, sin recargar |
| **Reclasificación (H3), después de medir** | 4299 → 4201 por 30.000: no operacionales 30.000, por clasificar 0 y **utilidad neta igual, 8.895.073**. 5299 → 5298 por 45.990: gastos de operación siguen en 66.490 y quedan 20.500 por clasificar. F29 sin cambio. Libro diario 23 asientos, 18.684.790 + 30.000 + 45.990 = **18.760.780** | n/a | ✅ exacto. El cierre pasa a "3 advertencias", con "$20.500 en Gastos por clasificar" (capturas 14 y 15) |
| **Borrador desde cotización (D12)** | Cotización de 2 × 150.000 neto → borrador tipo 33, neto 300.000, IVA 57.000, total 357.000, sin folio y sin envío | n/a | ✅ exacto. Al aprobar, la cotización queda "Aceptada" con "Revisar y emitir"; el borrador aparece en `/invoices` ("Borradores por emitir") y abre en el paso "Revisar y emitir" con "Los precios son los netos de la cotización, sin reconvertir. Todavía no se ha emitido nada" (captura 18) |

---

## Lo que entró desde la v6

| Pedido (v6) | Resultado v7 | Evidencia |
|---|---|---|
| B30 Escudo Financiero en $0 | ✅ cerrado | $5.910.610, igual a `/treasury`; sin datos devuelve `dataAvailable` y un mensaje (en B, sin caja: "No hay movimientos en Caja ni en Banco: el saldo inicial se toma como $0") |
| B32 sobrepago sin formato | ✅ cerrado | "$3.000.000 … ($2.975.000)" con `PAYMENT_EXCEEDS_BALANCE` |
| B33 vencimiento = emisión | ✅ en facturas · 🟡 en boletas POS nuevas (B35) | Ver la tabla de esperados |
| B34 tesorería con 201 y 202 sin asiento | ✅ cerrado | Cobros 9.436.700 y "sin contabilizar" aparte |
| B18 simulador CORFO inventado | ✅ cerrado (D11 y D12) | "Simulador de beneficios CORFO · No disponible · Todavía no contamos con el documento oficial del programa CORFO. Sin esa fuente no se estima ningún beneficio, nivel ni tasa." (captura 25) |
| F31 PDF de factura | ✅ cerrado | `factura-101.pdf`: "Estado SII: Importado · Pago: Pagada", "$1.190.000" (sin "$$") y "Copia informativa de un documento importado del registro del SII. No reemplaza al documento tributario original." `factura-201.pdf`: "Documento no aceptado por el SII: copia informativa sin validez tributaria." |
| F32 conciliación en `/treasury` | ✅ cerrado | ACCOUNTANT: "Tu rol no tiene acceso a la conciliación bancaria…" (captura 21). ADMIN: "Para cargar una cartola en CSV usa Conciliación bancaria". Ya no dice que la importación no existe |
| F34 título "Dashboard" en todas | ✅ cerrado (resto menor F45) | Cada página tiene su título ("Formulario 29 · SII-ERP AI", "Cuentas corrientes · SII-ERP AI"…). Quedan genéricos `/login`, `/register`, `/onboarding` y `/portal` |
| F35 textos sin traducir | ✅ cerrado | Se buscaron PAID, PENDING, VALID, ACCEPTED, POR_AGOTARSE, "Período ID", "$$", undefined y NaN en el texto de todas las páginas de los 3 roles: **0 apariciones**. "Vigente", "Por agotarse", "Liquidación de diciembre de 2026" |
| F36 `/payroll` no muestra la nómina al volver | ✅ cerrado | Al volver: "Liquidaciones calculadas — diciembre de 2026" con las 2 liquidaciones |
| F37 `/` con sesión muestra el login | ✅ cerrado | `/` con sesión → `/dashboard` en los 3 roles |
| F38 saldo de caja sin recargar | ✅ cerrado | −49.490 → −57.490 en la misma pantalla |
| F39 alta de empleados | ✅ cerrado (ADMIN y HR) | "Nuevo empleado" → `POST /payroll/employees` 201, "Empleado Pedro Rojas registrado" (captura 16). ACCOUNTANT sigue fuera de rol (captura 24) |
| F40 estado de la factura ignora el pago | ✅ cerrado | Dos badges: "Importado · Pagada", "Pendiente de envío · Pago pendiente", en `/invoices`, en el detalle, en el panel y en el PDF (captura 22) |
| F41 libro de ventas con el nombre propio | ✅ cerrado | Pantalla y `sales_report.pdf`: "Venta folio #201 — 78777777-5 Cliente Tres SpA". Libro de compras: "79444444-7 Proveedor Sur SA" (captura 23) |
| F42 margen con doble redondeo | ✅ cerrado | 99,3% con utilidad 8.871.510 |
| F43 modal de pago | ✅ cerrado | El subtítulo se actualiza ("saldo pendiente $690.000" tras el pago parcial), se bloquea el monto mayor al saldo y las cuentas corrientes, la tesorería y el panel se actualizan |
| H3 alta de activos fijos | ✅ | "Activo Notebook contabilidad registrado": 120 meses lineal, $900.000 (captura 20). No genera asiento al darlo de alta (ver observaciones) |
| H3 reclasificación de 4299/5299 | ✅ | Ver la tabla de esperados. La empresa sale de la sesión y se rechaza el asiento de otra empresa (pruebas de fugas) |
| D12 factura desde cotización | ✅ | Borrador con precios netos, tipo 33, sin folio. El tipo 34 aparece en el formulario ("Factura exenta electrónica (34)"); no se probó una cotización exenta |
| D11 energía fuera del menú | ✅ | `/energy` no está en el menú de ningún rol. Abierta por URL: vacía y coherente, con sus reglas de rol |

---

## Tabla por página

Columnas: estado v6 (ADMIN) → estado v7 por rol. **Tend.** compara ADMIN con la v6. "Fuera de rol ✅" = la página muestra "No tienes acceso a esta sección" con "Volver al panel". **Origen**: *real* = cada dato sale de un endpoint del backend que existe y responde, sin datos fijos ni simulados en el front; *parcial* = real, pero una parte declarada de la pantalla todavía no tiene backend (se dice en pantalla, sin inventar).

| Ruta | v6 | ADMIN | ACCOUNTANT | SALES | Tend. | Origen y endpoints (todos 200 salvo nota) | Qué se probó y qué dio |
|---|---|---|---|---|---|---|---|
| `/` | ✅ | ✅ | ✅ | ✅ | = (F37 ✅) | real | Con sesión redirige a `/dashboard` |
| `/login` | ✅ | ✅ | ✅ | ✅ | = | real (`/auth/login`) | Login por el formulario de ADMIN, ACCOUNTANT, SALES, USER y el ADMIN de B |
| `/register` | ✅ | ✅ | ✅ | n/a | = | real (`/auth/register`) | Registro por el formulario → 200 y pasa a `/onboarding` |
| `/onboarding` | ❔ | ❔ | ❔ | ❔ | = | real (`/company/profile`, `/company/onboarding/certificate`) | Datos de la empresa ✓. El paso del certificado necesita un `.p12` real → **verificable solo en staging**. Con ACCOUNTANT y SALES el certificado da 403 en silencio y se muestra el formulario (F48) |
| `/dashboard` | 🟡 | **🟡** | **🟡** | **🟡** | = (cambió la causa) | real (`/dashboard/finance/metrics`, `/financial-shield/health`, `/invoices`, `/sustainability/score`) | ✅ Escudo $5.910.610 = tesorería (B30 cerrado); Facturas pendientes 5 por $9.436.700 + 2 sin contabilizar; ventas del mes 11.349.700; ticket 1.261.078. **🟡 por F44:** "Facturas recientes" muestra "Comercial Andes SpA" (la propia empresa) en las compras 5001 a 5004, no las ordena por fecha y en la tarjeta angosta los nombres se cortan en "C." |
| `/invoices` | ✅ | ✅ | ✅ | ✅ | = | real (`/invoices`, `/invoices/drafts`) | 13 documentos; importación de 106 y 5004 desde el modal; estado SII y de pago en dos badges (F40); "Borradores por emitir" (D12) |
| `/invoices/[id]` | 🟡 | **✅** | **✅** | **✅** | ⬆ | real (`/invoices/{id}`, `/accounting/entries/by-invoice/{id}`, `/invoices/{id}/audit-trail`) | Vencimiento con su origen ("Plazo legal 30 días"); PDF correcto (F31); "Enviar al SII" del 201 → `CERTIFICATE_NOT_FOUND` "La empresa no tiene certificado digital cargado…" en un aviso. Factura de B → "Factura no encontrada" |
| `/invoices/new` | ✅ | ✅ | ✅ | ✅ | = | real (`/sii/caf`, `/company/profile`, `POST /invoices`) | Folio 201 (contador) y 202 (ventas): neto 300.000, IVA 57.000, total 357.000, un solo POST. Abre los borradores de D12 en "Revisar y emitir" |
| `/accounting/ledger` | ✅ | ✅ | ✅ | fuera de rol ✅ | = | real (`/accounting/entries`) | 12 → 21 → 23 asientos; 15.707.190 → 18.684.790 → 18.760.780; cuadrado |
| `/accounting/f29` | ✅ | ✅ | ✅ | fuera de rol ✅ | = | real (`/accounting/f29`, `/compliance/f29/alerts`) | 1.019.900 y 994.756 exactos |
| `/accounting/balance` | ✅ | ✅ | ✅ | fuera de rol ✅ | = | real (`/accounting/balance-sheet`) | 15.090.210 y 13.853.810, cuadra |
| `/accounting/income` | ✅ | ✅ | ✅ | fuera de rol ✅ | = | real (`/reports/income-statement`) | 99,3% (F42 cerrado); ingresos por clasificar aparte; tras reclasificar, "Ingresos no operacionales $30.000" |
| `/accounting/partners` | ✅ | ✅ | ✅ | fuera de rol ✅ | = | real (`/accounting/ledger/partners`, `/movements`, `POST …/payments`) | 4 pagos y sobrepago, exactos |
| `/accounting/reclassification` (nueva) | n/a | ✅ | ✅ | fuera de rol ✅ | nueva | real (`/accounting/accounts`, `/accounting/reclassifications/pending`, `POST /accounting/reclassifications`) | Lista 4299 ($30.000) y 5299 ($66.490), genera el asiento con partida doble y deja el saldo pendiente correcto |
| `/accounting/audit` | ❔ | ❔ | ❔ | fuera de rol ✅ | = | real (`/accounting/audit/sii-mirror` → 409) | "Falta conectar la empresa con el SII (certificado o token)". Sin texto crudo → **verificable solo en staging** |
| `/accounting/close` | ✅ | ✅ | ✅ | fuera de rol ✅ | = | real (`/accounting/periods/{p}/status`, `POST /period-close/audit`) | 4 advertencias con montos ($3.800.000, $66.490, $30.000; 1 de 2 sin conciliar por $400.000) → 3 tras reclasificar. No se cerró (irreversible) |
| `/accounting/annual-close` | ✅ | ✅ | ✅ | fuera de rol ✅ | = | real (`/annual-close/…`) | F22 1.074.364 |
| `/accounting/assets` | ✅ | ✅ | ✅ | fuera de rol ✅ | = (mejoró) | real (`/fixed-assets`) | Alta de activo por pantalla (H3) |
| `/accounting/tax-profile` | ✅ | ✅ | ✅ | fuera de rol ✅ | = | real | Creado por el contador: Pro Pyme general, 0,25% (fuera de los porcentajes) |
| `/banking` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | real (`/banking/connections`, `/banking/transactions`) | Pendiente "Pago Proveedor Sur SA $-400.000". La conexión real con Fintoc no se verificó |
| `/banking/reconciliation` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | real (`/banking/transactions/import`, `/matches`, `/reconcile`) | Cartola → "2 movimientos nuevos"; "Sugerencias" propone "Cobro factura N° 101" y concilia |
| `/compliance` | ✅ | ✅ | ✅ | fuera de rol ✅ | = | real (`/compliance/dashboard`) | Alerta real de la 5004 ("vence en 2 días (16-12-2026)"). La 5001 a 5003 ya vencieron el plazo de 8 días a la fecha de esta prueba (14-12) y por eso no aparecen. Cruce SII "no disponible" |
| `/crm/leads` | ✅ | ✅ | fuera de rol ✅ | ✅ | = | real (`/crm/leads`) | Ventas creó el lead |
| `/crm/quotes` | ✅ | ✅ | fuera de rol ✅ | ✅ | = (mejoró) | real (`/crm/quotes`, `/accept`, `/invoices/drafts`) | Cotización 2 × 150.000 → "Aprobar" → "Aceptada · Revisar y emitir" (D12) |
| `/documents` | ❔ | **✅** | **✅** | fuera de rol ✅ | ⬆ | real (`/dms`, `POST /dms`) | Con MinIO: "Contrato arriendo oficina · CONTRATO" en la lista y el archivo en el bucket bajo el id de la empresa (captura 19). "Analizar con IA" no se verificó (sin clave) |
| `/employee` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | real (`/payroll/employee/payslips`) | ADMIN sin ficha: "Tu usuario no está vinculado…". USER (Pedro): "Liquidación de diciembre de 2026 · Sueldo Líquido: $607.200" ("Período ID 1" corregido) |
| `/energy` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | parcial: endpoints reales vacíos; el módulo OCPP está simulado en el backend y **fuera del menú** (D11, `DEUDA-TECNICA.md`) | Vacía y coherente por URL |
| `/fees` | ✅ | ✅ | ✅ | fuera de rol ✅ | = | real (`/fees`, `/fees/import`) | "Se importaron 2 boletas."; "Vigente" |
| `/fleet` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | parcial (`/fleet/metrics`; el mapa dice "Sin proveedor de telemetría integrado") | 0 vehículos |
| `/inventory` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | real (`/inventory/products`) | 1.319.000; SKU-001 123 a $2.919 |
| `/mrp` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | real (`/mrp/bom`, `/mrp/work-order`) | Sin órdenes |
| `/payroll` | ✅ | ✅ | **fuera de rol ✅** | fuera de rol ✅ | = (mejoró) | real (`/payroll/employees`, `/payroll/payslips`, `/periods`, `/calculate`) | Alta de empleados (F39), nómina exacta, se ve al volver (F36) |
| `/pos` | ✅ | ✅ | fuera de rol ✅ | ✅ | = | real (`/pos/products/search`, `/pos/transactions`) | "Venta registrada · Boleta N° 1 · Total $9.000"; stock 73 → 123 tras la OC |
| `/procurement` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | real (`/procurement/orders`) | Crear, enviar y recibir: "Orden recibida" |
| `/projects` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | parcial (`/projects`; "El P&L por proyecto todavía no está expuesto por el backend") | Vacía |
| `/reports` | 🟡 | **✅** | **✅** | fuera de rol ✅ | ⬆ | real (`/invoices`) | Libros de ventas y compras con la contraparte correcta en pantalla y PDF (F41 cerrado) |
| `/settings` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | real (`/company/profile`, `/company/users`) | Empresa, usuarios y personal |
| `/settings/company` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | real | "Perfil de empresa actualizado correctamente" |
| `/sii` | ✅ | ✅ | ✅ | fuera de rol ✅ | = | real (`/sii/status`) | Último intento fallido con el mensaje en español del certificado; SII y DTE "Sin sincronización exitosa registrada" |
| `/sii/audit` | ❔ | ❔ | ❔ | fuera de rol ✅ | = | real (`/accounting/audit/sii-mirror` → 409) | **Verificable solo en staging** |
| `/sii/caf` | ✅ | ✅ | ✅ | fuera de rol ✅ | = | real (`/sii/caf`) | CAF 33 (201 a 210) y 39 (1 a 10) por pantalla; "Por agotarse" traducido |
| `/sustainability` | 🟡 | **✅** | fuera de rol ✅ | fuera de rol ✅ | ⬆ | real (`/sustainability/score`, `/esg-report`); el simulador CORFO ya no llama al backend | Eco-Score "Sin datos suficientes"; CORFO "No disponible" sin niveles ni tasas (B18 cerrado) |
| `/treasury` | ✅ | ✅ | ✅ (sube desde 🟡) | fuera de rol ✅ | = | real (`/treasury/cash-entries`, `/treasury/ai-forecast`) | Proyección exacta con "sin contabilizar" aparte; F38 y F32 cerrados. La calculadora FX dice "Tipo de cambio pendiente de definición" (sin inventar; ver F46) |
| `/wms` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | real (`/wms/picking`, `/wms/locations`) | Sin tareas |
| `/portal` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | parcial (`/b2b/orders/my-orders`; el rol `B2B_CLIENT` no existe en `UserRole`) | Lista vacía |

**IA:** ❔ sin clave. El entorno no tiene `GEMINI_API_KEY`, así que no se corrieron las 5 preguntas de `coordinacion/evals-ia/casos.md` (H4) ni "Analizar con IA" de `/documents`. No se inventaron resultados.

### Lo que no se verificó (no hay credenciales en el entorno): no verificado, no aprobado

| Qué | Estado |
|---|---|
| Conexión real con el SII (token y certificado): `/accounting/audit`, `/sii/audit` | No verificado. 409 `SII_TOKEN_MISSING` en español |
| Onboarding con un `.p12` real | No verificado |
| Sincronización del RCV de punta a punta con el SII | No verificado (los datos del RCV se cargaron por CSV, como en la v6) |
| Envío de DTE al SII | No verificado. Sin certificado, `CERTIFICATE_NOT_FOUND` en español |
| Correo SMTP | No verificado |
| Fintoc (conexión bancaria) | No verificado |
| mindicador.cl (UF, dólar, UTM) | No verificado: salida bloqueada. "Indicadores no disponibles" en el encabezado; la nómina usa valores guardados |
| IA (Gemini), evals de H4 | ❔ sin clave |

---

## Pedidos del MAPA-FUNCIONAL (14-11-2026)

### Las 10 llamadas a endpoints inexistentes

| Llamada del front | Estado v7 |
|---|---|
| `GET /invoices/{id}` | ✅ Existe y responde (detalle de factura) |
| `GET /accounting/entries/by-invoice/{id}` | ✅ Existe (pestaña Contabilidad del detalle) |
| `GET /invoices/{id}/audit-trail` | ✅ Existe (historial del detalle) |
| `GET /payroll/employees` | ✅ Existe (`/payroll`) |
| `GET /payroll/payslip/{id}/pdf` | ✅ El front ya no lo llama |
| `GET /fees` | ✅ Existe (`/fees`) |
| `GET /treasury/exchange-rates` | 🟡 **Sigue en el front como código muerto**: `treasury.service.ts:79-86` (`getExchangeRates`) llama a un endpoint que no existe y, si falla, devuelve tasas fijas (USD 945,50, EUR 1.020,30, UF 37.500,20). Ningún componente lo usa y la pantalla dice "pendiente de definición", así que no se ve. Conviene borrarlo (F46) |
| `GET /inventory/export/excel` | ✅ El front ya no lo llama |
| `GET /pos/products/search` | ✅ Existe (POS) |
| `DELETE /sso/users/{id}` | ✅ Existe (desactiva al usuario) |

Además se cruzaron las llamadas a la API de las 44 páginas (importaciones seguidas desde cada `page.tsx`) con los `@*Mapping` del backend. Todas las que se ejecutaron en los recorridos respondieron 200, o 404/409 cuando corresponde. No se encontró ningún dato fijo, mock ni simulación visible en las pantallas: se buscó `mock`, `Math.random`, `simulad` y respuestas fijas en `catch` en `src/`, y el único caso es F46. `create_mocks.py` ya no existe (D11).

### Las 8 pantallas sin acceso desde el menú

| Pantalla | Estado v7 |
|---|---|
| `/fees` | ✅ En el menú ("Boletas de honorarios", ADMIN y ACCOUNTANT) |
| `/banking` | ✅ En el menú ("Bancos", ADMIN y TREASURER) |
| `/accounting/audit` | ✅ En el menú ("Auditoría", ADMIN y ACCOUNTANT) |
| `/fleet` | ✅ En el menú ("Flota") |
| `/sustainability` | ✅ En el menú ("Sostenibilidad") |
| `/sii/audit` | Sigue **sin enlace**. Tiene regla de rol propia (ADMIN, ACCOUNTANT, AUDITOR) y título, pero solo se abre por URL. Es la misma consulta de `/accounting/audit` |
| `/energy` | **Fuera del menú a propósito** (D11), con su regla de rol |
| `/settings/company` | Sin enlace, pero es **la misma pantalla que la pestaña "Empresa" de `/settings`**, que sí está en el menú. Se puede eliminar |

También siguen sin enlace en el menú `/employee` (solo ADMIN, HR y USER) y `/portal` (solo ADMIN). Están definidas como rutas extra con su rol, como en la v6.

---

## Errores nuevos y abiertos

### Front

| # | Prioridad | Error | Archivo:línea |
|---|---|---|---|
| F44 | P3 | Panel, "Facturas recientes": muestra `recipientName`, que en una compra es la propia empresa ("Comercial Andes SpA" en las 5001 a 5004), en vez de la contraparte (`counterpartyName`, como hace `InvoiceTable`); no ordena por fecha (salen las compras del 01-12 antes que las ventas del 14-12); en la tarjeta angosta los nombres se cortan en "C." y los badges se salen del borde | `features/dashboard/components/RecentInvoices.tsx:55-59` |
| F45 | P3 | Título genérico "SII-ERP-AI" en `/login`, `/register`, `/onboarding` y `/portal`. `PAGE_TITLES` define los tres primeros, pero no se aplican fuera del layout del panel | `config/routes.ts:340-345` |
| F46 | P3 | Código muerto con datos fijos: `getExchangeRates` llama a `/treasury/exchange-rates` (no existe) y en el `catch` devuelve tasas inventadas. No lo usa ninguna pantalla | `features/treasury/services/treasury.service.ts:79-86` |
| F47 | P3 | POS: el `subtotal` de una línea del carrito no se actualiza al sumar unidades (se mandó `subtotal: 4500` con `quantity: 2`). El backend lo recalcula (9.000), así que no hay error de monto | `app/(dashboard)/pos/page.tsx:42` |
| F48 | P3 | `/onboarding` con ACCOUNTANT o SALES: muestra el formulario de la empresa aunque el certificado responde 403 (en silencio). Debería decir "fuera de rol" o solo lectura | `app/onboarding` |
| F21 | — | Cookie viva con store vacío: no se re-probó | |

### Backend

| # | Prioridad | Error | Archivo:línea |
|---|---|---|---|
| B35 | P3 | Las boletas nuevas del POS se guardan con vencimiento emisión + 30 y `PLAZO_LEGAL_30_DIAS`, no `CONTADO`. `InvoiceDueDatePolicy.assign` no distingue las boletas (39/41) y el POS no manda vencimiento; `SOURCE_CASH` solo lo usa la migración V19 para las antiguas. No cambia montos (la boleta queda pagada) | `modules/accounting/application/service/InvoiceDueDatePolicy.java:95-108`; `modules/pos/application/service/PosServiceImpl.java:127` |
| B36 | P3 (observación) | Panel: "Ventas del mes" (11.349.700) e "IVA Débito (Mes)" (1.812.137) incluyen los folios 201 y 202 sin asiento, mientras el F29 538 da 1.698.137. La etiqueta dice "Calculado sobre facturas de venta emitidas", así que no es engañoso, pero no sigue la regla de B34. Decidir si se alinea con el F29 | `/dashboard/finance/metrics` |
| B37 | P3 (texto) | El cierre y el estado de resultados todavía dicen "reclasifica con un asiento manual"; ya existe la pantalla de Reclasificación (H3). Podrían enlazarla | advertencias de `period-close/audit` y del estado de resultados |
| — | Observación | El alta de un activo fijo no genera asiento (el libro diario sigue en 23 asientos), así que el balance no lo muestra hasta registrar la compra. Es coherente si el activo llega por una factura de compra; conviene decirlo en la pantalla | `fixed_assets` |
| B4 | parcial | Las compras del RCV siguen en "Existencias por clasificar" (3.800.000), con advertencia; la OC ya va a "Mercaderías" | |
| B29 | — | POS sin giro → 500: no se re-probó (el giro se completó antes, igual que en la v6) | |

---

## Entrega para la demo a contadores

Se propone mostrar solo estas pantallas, todas ✅ en esta auditoría para el contador y con los montos comprobados a mano:

- **Libros y estados:** Libro diario, Balance, Estado de resultados, Formulario 29, Cierre anual (F22) y Perfil tributario.
- **Cuentas corrientes y pagos:** Cuentas corrientes con registro de cobros y pagos, y Reclasificación de 4299/5299.
- **Tesorería:** Flujo de caja (proyección con "sin contabilizar" aparte).
- **Compliance:** Salud tributaria (alertas de plazo de reclamo reales).
- **Facturación:** Facturas y documentos (listado, detalle y PDF), Boletas de honorarios, Folios CAF y Reportes (libros de ventas y compras).
- **Cierre:** Cierres de período (solo la auditoría previa; no cerrar en la demo, es irreversible).

**Fuera de la demo:**

| Qué | Motivo |
|---|---|
| Energía | Simulada; ya está fuera del menú (D11) |
| Flota, MRP, WMS, Proyectos y Portal B2B | Vacías o con partes sin backend |
| Sostenibilidad | Sin datos y CORFO "No disponible" |
| Auditoría tributaria y Auditoría SII | Necesitan token SII |
| Sincronización SII y Onboarding | Necesitan certificado |
| Gestor documental | Funciona con MinIO, pero el análisis de IA no está verificado |
| Panel | Hasta corregir F44: se puede mostrar el Escudo y las tarjetas, que están bien, pero no la lista "Facturas recientes" |

---

## Capturas

`coordinacion/auditoria-front-7/` (sobre la medición final, `3100917`):

| Archivo | Muestra |
|---|---|
| `01-panel-escudo-igual-tesoreria.png` | Escudo $5.910.610 igual a tesorería; Facturas pendientes 5 por $9.436.700 + 2 sin contabilizar; F44 en "Facturas recientes" |
| `02-tesoreria-cobros-9436700-proyectado-5910610.png` | Proyección exacta con los 2 documentos sin contabilizar aparte |
| `03-f29-1019900.png` / `04-f29-final-994756.png` | F29 del caso de control y F29 final |
| `05-f22-1074364.png` | F22 con perfil Pro Pyme creado en pantalla |
| `06-resultados-ingresos-por-clasificar.png` / `07-balance-final.png` | Cascada 8.895.073 y balance que cuadra |
| `08-pago-parcial-101.png` / `09-pago-total-5001-pagada.png` | Cobro parcial y pago total |
| `10-sobrepago-bloqueado-en-el-modal.png` | El modal impide el sobrepago, con montos en CLP |
| `11-cuentas-corrientes-tras-pagos.png` | Cliente Uno 4.022.200 y Proveedor Sur 3.260.600 |
| `12-conciliacion-sugerencia-cobro-101.png` / `13-cierre-4-advertencias.png` | Sugerencia de conciliación y auditoría del cierre |
| `14-reclasificacion-pendientes.png` / `15-resultados-tras-reclasificar.png` | Reclasificación de 4299/5299 y su efecto |
| `16-alta-empleado-por-pantalla.png` / `17-nomina-calculada.png` | F39 y nómina exacta |
| `18-borrador-desde-cotizacion.png` | D12: borrador con precios netos, sin emitir |
| `19-documentos-con-minio.png` / `20-alta-activo-fijo.png` | `/documents` con MinIO y alta de activo |
| `21-contador-conciliacion-sin-permiso.png` | F32: mensaje claro para el contador |
| `22-factura-201-estado-sii-y-pago.png` / `23-libro-ventas-con-receptor.png` | F40 y F41 |
| `24-contador-payroll-fuera-de-rol.png` / `25-sostenibilidad-corfo-no-disponible.png` | Decisión del dueño sobre `/payroll` y B18 |
| `factura-101.pdf`, `factura-201.pdf`, `sales_report.pdf`, `purchases_report.pdf` | PDF generados por la pantalla (F31, F41) |
| `fugas-resultado.txt` | Las 44 pruebas de fugas, con los ids reemplazados por `<id>` |

## Scripts

`coordinacion/auditoria-front-7/scripts/`:

- **Base de la v6, con los puertos de la v7:** 8190, 3190, 55490, 6490 y MinIO en 9190.
- **`escenario.sh`:** todo el recorrido de la v6 por pantalla, más la cotización de D12 (`escenario-cotizacion.sh`).
- **`escenario-final.sh`:** reclasificación, activo fijo y documento, después de medir.
- **`fugas.mjs`:** las 44 pruebas entre empresas.
- **`walk.mjs`:** el recorrido por rol, ahora con el título de cada página.

`start-back.sh` lee las claves de un archivo fuera del repo; no trae ninguna clave real.

Para repetir la medición:

1. Levantar la pila con una base vacía.
2. Correr `escenario.sh <dir>`.
3. Correr `escenario-final.sh <dir>`.
4. Correr `node fugas.mjs seed.json` y `node walk.mjs seed.json <ROL> <dir>` por rol.

## Límites de esta auditoría

- Las fechas de lo que se crea por pantalla son las del día de la prueba (14-12-2026), no las de la v6 (08-12). Ningún monto cambia, pero sí las alertas de `/compliance` y los vencimientos de 201 y 202 (ver "Datos de prueba").
- Sin saldo inicial de banco, igual que en la v6: Banco queda en −738.000.
- El ingreso de caja sin tipo se registró por la API, igual que en la v6.
- La boleta de honorarios "Diseñadora Dos" se ve como "DiseÃ±adora Dos": el CSV de prueba está en UTF-8 y el backend lo lee como ISO-8859-1 (como los entrega el SII). Es un efecto del archivo, como en la v6.
- No se ejecutaron acciones irreversibles (cerrar período, cerrar año, emitir el borrador de D12).
- Las capturas muestran el área visible del panel (1440 × 1000); el texto completo de cada página se guardó en los JSON del recorrido, que no se suben al repo.
