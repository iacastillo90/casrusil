# Auditoría funcional del front (v5): cierre de la ola 2

- **Rama:** `docs/auditoria-front-5`, desde `origin/integracion` en `892a9a3` (merge del PR #60; ola 2 completa: #56, #57, #58, #59, #60, #61).
- **Fecha:** 2026-12-08.
- **Tipo:** solo lectura. No se modificó código. Este archivo y las capturas de `coordinacion/auditoria-front-5/` son lo único que se agrega.
- **Método:** el mismo de la v4 (`coordinacion/AUDITORIA-FRONT-4.md`): los mismos datos de prueba con fechas en diciembre de 2026, los mismos resultados esperados calculados a mano, las 43 páginas como **ADMIN** y como **ACCOUNTANT**, y las páginas de ventas y facturación como **SALES**. Login real por el formulario en cada recorrido. Misma escala: ✅ conectada y correcta · 🟡 conectada pero con resultados incorrectos o acciones que fallan · ❌ datos fijos, éxito falso o engaño · ❔ no verificable (motivo).

## Fugas entre empresas: ninguna (crítico)

No se encontró ninguna fuga. Se repitieron las pruebas de la v4 y se agregaron las de los módulos nuevos de la ola 2, siempre con la sesión de la empresa B contra recursos de A:

| Prueba | Resultado |
|---|---|
| Factura de A abierta desde B (pantalla y API) | 404, "La factura solicitada no existe en tu empresa" |
| Orden de compra de A: leerla y **recibirla** desde B | 404 en ambas |
| Movimiento bancario de A: `/matches` e `/ignore` desde B | 404 en ambas |
| Empleado 1 de A desde B | 404; B ve 0 empleados |
| Vincular un empleado de A a un usuario de B | 400 "El usuario no es miembro activo de esta empresa" |
| POS, inventario, CAF, bancos y perfil tributario de B | Vacíos o 404; `GET /pos/products/search?query=SKU-001` desde B → 404 |
| F29 y cuentas corrientes de B | Solo su venta "SECRETO DE B" (neto 9.999.000) |

## Resultado en una tabla

| Rol | Páginas | ✅ | 🟡 | ❌ | ❔ | v4 (✅) | Cambio |
|---|---|---|---|---|---|---|---|
| ADMIN | 43 | **31 (72,1%)** | 7 | 1 | 4 | 24 (55,8%) | **+7 páginas** (+16,3 pts) |
| ACCOUNTANT, las 43 | 43 | **32 (74,4%)** | 6 | 1 | 4 | 10 (23,3%) | **+22 páginas** (+51,1 pts) |
| ACCOUNTANT, su menú (las 20 de la v4) | 20 | **11 (55,0%)** | 6 | 1 | 2 | 6 (30,0%) | +5 |
| SALES, su menú (ventas y facturación) | 7 | **6 (85,7%)** | 1 | 0 | 0 | 3 (42,9%) | +3 |

- Página nueva: `/accounting/tax-profile` (perfil tributario, #61). Queda fuera de los porcentajes para que la comparación con la v4 sea válida; está ✅ para ADMIN y ACCOUNTANT y bloqueada con mensaje claro para SALES. Con ella el menú del contador tiene 21 páginas y 12 ✅.
- **Subieron 8 páginas** para ADMIN, **bajó 1** (`/compliance`, que dejó de dar 500 pero ahora muestra una alerta inventada) y 34 siguen igual.
- El salto del contador en "las 43" viene de la **guardia por rol (#61)**: las 18 páginas que no son suyas ahora dicen "No tienes acceso a esta sección" con "Volver al panel", en vez de 403 crudos o listas vacías. Dentro de su menú quedan las mismas 🟡 que ADMIN.
- Todos los cálculos de la ola 2 dan exacto: **F29 con PPM 1.019.900**, F22 1.136.864, nómina, stock, POS y compras. Lo que queda en 🟡 son sobre todo pantallas que **no muestran lo que el backend ya entrega** (estado de resultados, cuentas corrientes) y dos errores de backend nuevos (alerta fija en `/compliance` y vencimientos en tesorería).

---

## Pila usada

| Pieza | Valor |
|---|---|
| Backend | `bootJar` de `integracion` @ `892a9a3`, `java --enable-preview`, perfil `dev`, puerto **8140**, `app.cors.allowed-origins=http://localhost:3140` |
| Base | PostgreSQL 16 local, puerto 55440, base **vacía** `siierp_audit5` creada por Flyway (V1 a V17, 18 migraciones, sin intervención) |
| Redis | 6440, configurado solo con `spring.data.redis.*` / `REDIS_HOST`: conecta (B25 cerrado) |
| Front | `next dev -p 3140` con `BACKEND_INTERNAL_URL=http://localhost:8140` |
| Navegador | Chrome con Playwright (scripts de la v4 adaptados a los puertos, fuera del repo). Login por el formulario |
| Fuera de la pila | MinIO, SMTP, certificado y token SII, Fintoc, `GEMINI_API_KEY` y salida a mindicador.cl (bloqueada en este entorno: sirvió para probar el respaldo de los indicadores) |

## Datos de prueba

Los mismos de la v4, en el mismo orden. Diferencias de método, todas a favor de probar lo nuevo:

- **Empleados por la API nueva** (`POST /payroll/employees`, #57) en vez de SQL. La API rechazó los RUT de la v4 por dígito verificador (15111111-1 y 16222222-2 son inválidos); se usaron 15111111-4 y 16222222-8, con los mismos sueldos. Pedro Rojas quedó vinculado al usuario USER para probar `/employee`.
- **Perfil tributario por la pantalla nueva**: el contador lo creó desde `/accounting/annual-close` → "Crear perfil tributario" (Pro Pyme general 14 D N°3, PPM 0,25%). Nada por API.
- Además de la v4: un CAF tipo 39 de prueba (folios 1 a 10) para probar la boleta del POS, una venta POS de 2 × SKU-001, una orden de compra recibida (50 × SKU-001 a $2.800), una cartola CSV con 2 movimientos y el perfil de la empresa (giro, acteco y comuna) completado desde `/settings/company`.
- Lo agregado durante la prueba, igual que en la v4: venta importada folio 106 (neto 100.000) desde el modal de `/invoices`, dos boletas de honorarios (100.000 y 50.000) desde `/fees`, CAF 33 (201 a 210) desde `/sii/caf`, folio 201 emitido por el contador y 202 por ventas (neto 300.000 cada uno), período de nómina de diciembre y un movimiento de caja (egreso 8.000) registrado por el contador.

### Resultados esperados (cálculo a mano) contra lo obtenido

| Concepto | Esperado | Obtenido v4 | Obtenido v5 |
|---|---|---|---|
| F29: 538 / 520 / 089 / 503 | 1.696.700 / 722.000 / 974.700 / 8.930.000 (con el folio 106) | ✅ | ✅ idénticos |
| F29: PPM (062) | 0,25% × 8.930.000 = **22.325** | ❌ no aparece | ✅ 22.325, con base 563 = 8.930.000 |
| F29: 151 retención honorarios | 15.250 + 7.625 = **22.875** | ✅ | ✅ 22.875 |
| F29: total a pagar | 974.700 + 22.875 + 22.325 = **1.019.900** | ❌ 997.575 | ✅ **1.019.900** (captura 01) |
| Libro diario | 12 asientos (los 11 de la v4 + folio 106), debe = haber = **15.707.190** | ✅ | ✅ |
| Balance | Caja 441.510 · Clientes 10.626.700 · IVA CF 722.000 · Proveedores 4.522.000 · IVA DF 1.696.700 | ✅ | ✅ |
| Estado de resultados | Ingresos operacionales 8.930.000 (sin el aporte de 500.000) · gastos 58.490 · ingreso no operacional 500.000 | 🟡 9.330.000 operacionales | 🟡 backend ✅, pantalla 🟡 (ver abajo) |
| Cuentas corrientes | Cliente Uno 5.212.200 · Cliente Dos 5.414.500 · **Proveedor Sur 4.522.000** · vencido 0 (vencen a 30 días) | 🟡 sin proveedor | 🟡 montos ✅, proveedor listado como cliente |
| Stock y valorización | 75 / 12 / 5 · **1.185.000** | ✅ | ✅ |
| POS 2 × SKU-001 a $4.500 | Stock 75 → **73**; boleta; asiento Caja 9.000 / Ventas 7.563 / IVA 1.437 y costo 6.000 | 🟡 stock no baja | ✅ idéntico, boleta N° 1 |
| Orden recibida 50 × $2.800 | Stock 73 → **123**; costo promedio 2.918,70; asiento Existencias 140.000 / 210110 Facturas por recibir 140.000 | n/a | ✅ idéntico; Proveedor Sur sube a 4.662.000 |
| Nómina | Pedro líquido **607.200**; Ana **1.140.624**; descuentos **421.291**; líquido **1.747.824** | ✅ | ✅ al peso; Previred descarga |
| F22 | RLI 9.271.510 × 12,5% = **1.158.939**; PPM 22.075; a pagar **1.136.864** | ✅ (perfil por API) | ✅ con perfil creado en pantalla, y con la advertencia Pro Pyme visible |

Nota sobre el F22: su PPM (22.075) es 0,25% de 8.830.000 porque se calculó antes de importar el folio 106; el F29 (22.325) se calculó después. Es el mismo orden de la v4.

---

## Lo que la ola 2 dijo haber resuelto

| Pedido | Resultado | Evidencia |
|---|---|---|
| F29 con PPM, total 1.019.900 (PPM 22.325) | ✅ | Códigos 563 y 062 en pantalla; total 1.019.900 (captura 01). Tras la venta POS el total pasa a 1.021.356 (IVA 1.437 + PPM 19), también correcto |
| Estado de resultados con costo de ventas y sin el aporte de caja como ingreso operacional | 🟡 | **Backend ✅**: `operatingIncome` 8.871.510, `nonOperatingIncome` 500.000 y dos `warnings` (costo de ventas 0 con 3.800.000 en existencias; aporte fuera de operacionales). **Pantalla 🟡**: muestra Ingresos 8.930.000 − Costo 0 = Utilidad bruta 8.930.000 − Gastos 58.490 = "**Utilidad neta 9.371.510**" (la resta no cuadra: faltan los 500.000 no operacionales) y "**Margen neto 104,9%**"; no muestra las advertencias (captura 02). El costo de ventas sigue en 0 porque las compras quedan en "existencias por clasificar" |
| Cuentas corrientes con Proveedor Sur 4.522.000 y vencimientos reales | 🟡 | **Backend ✅**: Proveedor Sur 4.522.000 con `partnerType: SUPPLIER`, `nextDueDate` 31-12 y deuda vencida 0; ya no suma los folios 201 y 202 sin asiento (B26 cerrado). **Pantalla 🟡**: una sola tabla "**Clientes con saldo pendiente**", columna "Cliente", con Proveedor Sur adentro; no muestra el próximo vencimiento (captura 03) |
| Cierre de mes con las advertencias del backend | ✅ | "0 bloqueos · 2 advertencias", con el texto de cada una (captura 04). Detalle menor: el monto llega sin formato desde el backend ("$3858490.00") |
| Pantalla de perfil tributario y F22 sin cargar nada por API | ✅ | Sin perfil: mensaje y botón "Crear perfil tributario" (captura 06). El contador lo creó en la pantalla; el F22 sale exacto con la advertencia Pro Pyme (captura 05) |
| PDF de factura y `/reports` al cambiar de libro | ✅ / 🟡 | El PDF se descarga (`factura-101.pdf`) y `/reports` ya no se cae al cambiar a compras ni a balance; el PDF del libro de compras también descarga. Defectos nuevos: en el libro de compras la columna muestra **el RUT de la propia empresa** (76111111-6) en vez del proveedor, en pantalla y en el PDF (captura 07); el PDF de la factura dice "Total: **$$1.190.000**", "Estado: PENDING" y "Esta factura es un documento electrónico válido" para un documento importado en ambiente de certificación |
| Páginas fuera de rol: mensaje claro en español | ✅ | Las 18 páginas ajenas del contador y las 32 de ventas (33 con el perfil tributario) muestran "No tienes acceso a esta sección · Tu rol no incluye esta parte del sistema… · Volver al panel" sin llamar a la API (captura 08). **Única excepción:** la pestaña "Conciliación Bancaria" dentro de `/treasury` (página que sí es del contador) muestra el 403 crudo "You don't have permission to access this resource" con "Reintentar" (captura 15) |
| POS: la venta baja el stock y genera boleta y asiento | ✅ | Ventas cobró 2 × Resma: "Venta registrada · Boleta N° 1 · Total $9.000. El stock y el asiento quedaron registrados" (captura 09); stock 73; asiento con costo de ventas. Requiere un CAF tipo 39 (se cargó uno de prueba). **Antes de completar el giro de la empresa la venta respondió 500** (el backend no traduce la falta de giro a 422 fuera del módulo SII) |
| Compras: la orden recibida suma stock y crea la cuenta por pagar | ✅ | Crear → Enviar → Recibir: "El stock de los productos y la cuenta por pagar quedaron registrados" (captura 10); la línea viaja con `productId: 1`; stock 123; asiento contra 210110 |
| Encabezado sin valores falsos cuando mindicador.cl no responde | ✅ | "Indicadores no disponibles" en el encabezado; la API responde `status: NO_DISPONIBLE` con el motivo (captura 12). Ya no aparecen UF 36.500 / USD 980 / UTM 0 |

---

## Tabla por página

Columnas: estado v4 (ADMIN) → estado v5 por rol. **Tend.** compara ADMIN con la v4. "Fuera de rol ✅" = la página muestra el aviso de acceso de la guardia por rol (en la v4 eran 🟡 o ❌).

| Ruta | v4 | ADMIN | ACCOUNTANT | SALES | Tend. | Qué se probó y qué dio | Causa / archivo |
|---|---|---|---|---|---|---|---|
| `/` | ✅ | ✅ | ✅ | ✅ | = | Redirige a `/login`. Detalle: también con la sesión abierta muestra el formulario de login en vez de ir al panel | front `app/page.tsx:4` (F37) |
| `/login` | ✅ | ✅ | ✅ | ✅ | = | Login por formulario de los 3 roles | n/a |
| `/register` | ✅ | ✅ | ✅ | n/a | = | Registro por formulario → 200 y **pasa directo a `/onboarding`** (F22 cerrado) | n/a |
| `/onboarding` | ❔ | ❔ | ❔ | ❔ | = | Pide giro, acteco y comuna; el paso del certificado necesita un .p12 real | n/a |
| `/dashboard` | 🟡 | 🟡 | 🟡 | ✅ | = | Ventas del mes 11.340.700 ✓, IVA débito 1.810.700 ✓, **Facturas pendientes 8 por $11.340.700** (solo ventas: B8 cerrado) ✓, ticket 1.417.588 ✓, barra de diciembre sobre "Dic" (F17 cerrado) ✓, indicadores "no disponibles" ✓. Queda: el **Escudo Financiero dice "Saldo proyectado a 30 días $0 · Saludable"** mientras `/treasury` proyecta $7.261.210. SALES no ve el Escudo y todo lo que ve es correcto | backend `FinancialShieldService.java:33-39` (B30) |
| `/invoices` | ✅ | ✅ | ✅ | ✅ | = | 11 documentos, columna Libro, importación del folio 106 desde el modal ("Se importaron 1 documentos") | n/a |
| `/invoices/[id]` | 🟡 | 🟡 | 🟡 | 🟡 | = (mejoró por dentro) | Asiento correcto en la pestaña Contabilidad ✓; a un documento importado ya no se le ofrece "Enviar al SII" ("No lo emitió este sistema…") (F18 cerrado) ✓; ventas no ve el botón (F19 cerrado) ✓; el contador envía el 201 y ve el error real del certificado ✓. **"Descargar PDF" ya descarga**, pero el PDF dice "$$1.190.000", "Estado: PENDING" y "documento electrónico válido"; el historial dice "CREATED · Invoice folio 101 created" | front `features/invoicing/components/InvoicePDF.tsx:188,302,309` (F31) |
| `/invoices/new` | ✅ | ✅ | ✅ | ✅ | = (SALES ⬆) | Folio 201 (contador) y 202 (ventas): neto 300.000, IVA 57.000, total 357.000, 1 solo POST. A ventas le explica que no puede ver los folios y que se le avisará al emitir (F20 cerrado) | n/a |
| `/accounting/ledger` | ✅ | ✅ | ✅ | fuera de rol ✅ | = | 12 asientos, debe = haber = 15.707.190, partida doble cuadrada | n/a |
| `/accounting/f29` | 🟡 | ✅ | ✅ | fuera de rol ✅ | ⬆ | Todos los códigos exactos, PPM 22.325, total 1.019.900 | backend B23 cerrado |
| `/accounting/balance` | ✅ | ✅ | ✅ | fuera de rol ✅ | = | Activos 15.590.210 = pasivos 6.218.700 + patrimonio 9.371.510 | n/a |
| `/accounting/income` | 🟡 | 🟡 | 🟡 | fuera de rol ✅ | = (backend arreglado) | Ver "Lo que la ola 2 dijo haber resuelto": la resta no cuadra, margen 104,9%, sin advertencias, costo de ventas 0 | front `app/(dashboard)/accounting/income/page.tsx:68-115` (F28); backend costo de ventas (B4 parcial) |
| `/accounting/partners` | 🟡 | 🟡 | 🟡 | fuera de rol ✅ | = (backend arreglado) | Montos exactos; Proveedor Sur aparece bajo "Clientes con saldo pendiente"; sin vencimiento | front `features/accounting/components/partner-ledger.tsx:52,69` (F29) |
| `/accounting/audit` | ❔ | ❔ | ❔ | fuera de rol ✅ | = | 409 "SII Token not found. Authenticate first." (sin token SII; texto crudo en inglés) | backend (F35) |
| `/accounting/close` | 🟡 | ✅ | ✅ | fuera de rol ✅ | ⬆ | Muestra las 2 advertencias del backend (F23 cerrado). No se ejecutó el cierre (irreversible) | n/a |
| `/accounting/annual-close` | 🟡 | ✅ | ✅ | fuera de rol ✅ | ⬆ | Sin perfil: botón a la pantalla nueva; con perfil: F22 exacto y advertencia Pro Pyme visible (F10 y B10 cerrados) | n/a |
| `/accounting/assets` | ✅ | ✅ | ✅ | fuera de rol ✅ | = | Depreciación → "Depreciación mensual calculada y guardada." Sigue sin botón de alta de activos | n/a |
| `/accounting/tax-profile` (nueva) | n/a | ✅ | ✅ | fuera de rol ✅ | nueva | Crear y editar perfil; guarda `ppmRate` 0.0025 desde "0,25" | n/a |
| `/banking` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = (otros roles ⬆) | ADMIN: conexiones y transacciones. Contador y ventas: aviso de acceso (antes ❌ con secciones vacías) | n/a |
| `/banking/reconciliation` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | **Importar cartola CSV** → "2 movimientos nuevos"; reimportar → "0 nuevos, 2 ya estaban cargados"; "Sugerencias" consulta `/matches` y dice que no hay asientos de Banco del mismo monto (captura 11). No hay forma de aplicar el abono del cliente a su factura (flujo de pago pendiente) | n/a |
| `/compliance` | 🟡 | **❌** | **❌** | fuera de rol ✅ | ⬇ | Ya no da 500, pero muestra como **crítica** la alerta "Factura Folio #7743 de Proveedor 'Computación Spa' está en el día 7…", que **no existe**: está escrita en el código y sale para cualquier empresa. El "Cruce con el SII" dice "Documentos en el ERP: 0" con 12 cargados (captura 13) | backend `AcuseReciboScheduler.java:35-39` (B27) |
| `/crm/leads` | ✅ | ✅ | fuera de rol ✅ | ✅ | = | Ventas creó el lead "Cliente Tres SpA" | n/a |
| `/crm/quotes` | ✅ | ✅ | fuera de rol ✅ | ✅ | = | Ventas creó una cotización 2 × 150.000 → 300.000 en borrador | n/a |
| `/documents` | ❔ | ❔ | ❔ | fuera de rol ✅ | = | Lista vacía; la subida necesita MinIO | n/a |
| `/employee` | 🟡 | ✅ | fuera de rol ✅ | fuera de rol ✅ | ⬆ | ADMIN (sin ficha): "Tu usuario no está vinculado…". USER vinculado a Pedro: ve su liquidación de $607.200 (B15 cerrado en la API). Texto "Liquidación - Período ID 1" | front texto (F35) |
| `/energy` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | Vacío y coherente | n/a |
| `/fees` | 🟡 | ✅ | ✅ | fuera de rol ✅ | ⬆ | Importación de 2 boletas ✓; un archivo sin columna de folio se rechaza con el motivo, ya no se guarda con folio 0 (B9 cerrado). Estado "VALID" en inglés | front texto (F35) |
| `/fleet` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | 0 vehículos | n/a |
| `/inventory` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | Valorización 1.185.000; después del POS y la compra, SKU-001 en 123 | n/a |
| `/mrp` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | Sin órdenes | n/a |
| `/payroll` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | Abrir período (UF 39.731,79 / UTM 69.751), calcular: exacto; Previred descarga. Al volver a la página no muestra la nómina ya calculada, y no hay pantalla de alta de empleados (solo API) | front (F36, F39) |
| `/pos` | 🟡 | ✅ | fuera de rol ✅ | ✅ | ⬆ | Venta con stock, boleta N° 1 y asiento (B16 cerrado); código inexistente → "No existe un producto con el código…". Sin giro en la empresa: 500 | backend B29 |
| `/procurement` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | Crear, enviar y recibir; stock y cuenta por pagar | n/a |
| `/projects` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | Vacía | n/a |
| `/reports` | ❌ | 🟡 | 🟡 | fuera de rol ✅ | ⬆ | No se cae al cambiar de libro (F16 cerrado); PDF descarga; Excel deshabilitado en compras con explicación. **Libro de compras con el RUT propio en vez del proveedor** | front `features/reports/hooks/useReports.ts:31-32` (F30) |
| `/settings` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = (otros roles ⬆) | "Perfil Incompleto" correcto mientras faltaban giro, acteco y comuna; contador y ventas ya no ven el falso "Perfil Incompleto" | n/a |
| `/settings/company` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | Al guardar giro, acteco y comuna: "Perfil de empresa actualizado correctamente", `profileComplete: true` y el aviso desaparece | n/a |
| `/sii` | 🟡 | ✅ | ✅ | fuera de rol ✅ | ⬆ | Tras un intento fallido, SII y DTE dicen "Sin sincronización exitosa registrada · Pendiente" (F25 cerrado); "Forzar" y el botón del encabezado muestran el error real | n/a |
| `/sii/audit` | ❔ | ❔ | ❔ | fuera de rol ✅ | = | 409 sin token SII | n/a |
| `/sii/caf` | ✅ | ✅ | ✅ | fuera de rol ✅ | = | Carga de CAF 33 (201–210) y 39 (1–10); tras emitir, actual 203 y 8 disponibles. Estado "POR_AGOTARSE" sin traducir | front texto (F35) |
| `/sustainability` | 🟡 | 🟡 | fuera de rol ✅ | fuera de rol ✅ | = | Eco-Score "Sin datos suficientes" ✓. Sigue el simulador CORFO "**Silver, 5% de rebaja fiscal**" sin ningún dato ambiental | backend B18 abierto |
| `/treasury` | 🟡 | 🟡 | 🟡 | fuera de rol ✅ | = (mejoró por dentro) | Proyección real (B17 cerrado): saldo 442.510, cobros 11.340.700, pagos 4.522.000, proyectado 7.261.210, sin "(simulada)". Pero dice "**8 documentos por cobrar vencidos**" y "3 por pagar vencidos", cuando ninguno vence antes del 31-12 (cuentas corrientes dice vencido $0) (captura 14). La pestaña "Conciliación Bancaria" dice que la importación de cartolas "está pendiente de definición de formato" (ya existe) y al contador le muestra el 403 crudo | backend `Invoice.java:121` (B28); front `features/treasury/components/BankStatementUpload.tsx:40`, `ReconciliationInterface.tsx:87` (F32) |
| `/wms` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | Sin tareas | n/a |
| `/portal` | ✅ | ✅ | fuera de rol ✅ | fuera de rol ✅ | = | Lista vacía | n/a |

Consola: SALES ya no recibe el 403 de `/sii/status` en cada página (F27 cerrado): 0 errores de consola en su recorrido salvo la factura ajena (404 esperados).

**IA:** ❔. No hay `GEMINI_API_KEY` en el entorno, así que no se corrieron las 5 preguntas de `coordinacion/evals-ia/casos.md`. Sin clave, el chat responde el mensaje seguro con referencia ("No pude procesar tu solicitud en este momento… referencia be42de1beefe"), sin el error crudo del proveedor.

---

## Qué subió, qué bajó, qué sigue igual (ADMIN)

**Subieron (8):** `/accounting/f29` (🟡→✅), `/accounting/close` (🟡→✅), `/accounting/annual-close` (🟡→✅), `/employee` (🟡→✅), `/fees` (🟡→✅), `/pos` (🟡→✅), `/sii` (🟡→✅), `/reports` (❌→🟡).

**Bajó (1):** `/compliance` (🟡→❌): el 500 se arregló, pero la pantalla ahora muestra una alerta crítica inventada.

**Siguen igual (34):** 24 ✅, 6 🟡 (`/dashboard`, `/invoices/[id]`, `/accounting/income`, `/accounting/partners`, `/sustainability`, `/treasury`) y 4 ❔. De las 🟡, cuatro mejoraron por dentro: estado de resultados y cuentas corrientes ya están bien en el backend y solo falta la pantalla; el PDF ya se genera; la tesorería ya no usa montos fijos.

## El contador, en concreto

Ya puede hacer de punta a punta: crear el perfil tributario, ver el F29 con PPM y el total exacto, calcular el F22, auditar el cierre viendo las advertencias, cargar CAF, emitir, importar honorarios, revisar libro diario y balance, exportar reportes en PDF y registrar caja. Fuera de su rol ya no ve nada engañoso.

Lo que todavía no le sirve:
1. **Salud tributaria con una alerta inventada** (B27): "Folio #7743 de Computación Spa" en cualquier empresa.
2. **Estado de resultados que no cuadra en pantalla** (F28): utilidad neta mayor que la utilidad bruta, margen 104,9%, sin las advertencias que el backend ya manda.
3. **Cuentas corrientes con el proveedor como cliente** y sin vencimientos (F29).
4. **Tesorería que da todo por vencido** (B28) y una pestaña de conciliación con el 403 crudo (F32).
5. **Libro de compras con el RUT propio** (F30).

---

## Errores de FRONT

Estado de los de la v4 (F16 a F27):

| # v4 | Estado v5 | Nota |
|---|---|---|
| F10 F22 sin pantalla de perfil | ✅ cerrado | `/accounting/tax-profile` |
| F16 react-pdf roto | ✅ cerrado | Quedan defectos de contenido: F30 y F31 |
| F17 Barra de diciembre sobre "Sep" | ✅ cerrado | |
| F18 "Enviar al SII" en importados | ✅ cerrado | |
| F19 Botones que el rol no puede usar | ✅ cerrado | Guardia por rol; ventas no ve "Enviar al SII" |
| F20 Ventas sin aviso de folios | ✅ cerrado | |
| F21 Cookie viva con store vacío | ❔ no re-probado | |
| F22 Registro sin aviso ni onboarding | ✅ cerrado | Pasa a `/onboarding` |
| F23 Cierre y F22 sin `warnings` | ✅ cerrado | |
| F24 Sin guardia de ruta por rol | ✅ cerrado | Excepto la pestaña de conciliación dentro de `/treasury` (F32) |
| F25 "Última sincronización: hace un momento" tras un fallo | ✅ cerrado | |
| F26 Textos | ✅ cerrado | Quedan otros (F35) |
| F27 `/sii/status` para todos los roles | ✅ cerrado | |

Nuevos:

| # | Prioridad | Error | Archivo:línea |
|---|---|---|---|
| F28 | **P1** | El estado de resultados ignora `nonOperatingIncome`, `operatingIncome` y `warnings`: la pantalla resta mal (8.930.000 − 58.490 = "9.371.510") y muestra margen neto 104,9% | `app/(dashboard)/accounting/income/page.tsx:68-115` |
| F29 | **P1** | Cuentas corrientes: una sola tabla "Clientes con saldo pendiente" con columna "Cliente" que incluye a los proveedores; ignora `partnerType` y `nextDueDate` | `features/accounting/components/partner-ledger.tsx:52,69` |
| F30 | P2 | Libro de compras (pantalla y PDF) muestra `receiverRut` (la propia empresa) en vez del RUT del proveedor | `features/reports/hooks/useReports.ts:31-32` |
| F31 | P2 | PDF de la factura: "Total: $$1.190.000", "Estado: PENDING" sin traducir, "Esta factura es un documento electrónico válido" en documentos importados o de certificación | `features/invoicing/components/InvoicePDF.tsx:188,302,309` |
| F32 | P2 | `/treasury` → "Conciliación Bancaria": dice que la importación de cartolas está pendiente (ya existe en `/banking/reconciliation`) y al contador le muestra el 403 crudo en inglés con "Reintentar" | `features/treasury/components/BankStatementUpload.tsx:40`; `features/treasury/components/ReconciliationInterface.tsx:87` |
| F34 | P3 | El título del encabezado dice "Dashboard" en todas las páginas | `components/layout/Header.tsx:70` |
| F35 | P3 | Textos sin traducir: "VALID" (honorarios), "POR_AGOTARSE" (CAF), "CREATED · Invoice folio … created" (historial), "Liquidación - Período ID 1" (`/employee`), 409 "SII Token not found…" mostrado tal cual | `app/(dashboard)/employee/page.tsx:68` y otras |
| F36 | P3 | `/payroll` no muestra la nómina ya calculada al volver a entrar | `app/(dashboard)/payroll/page.tsx` |
| F37 | P3 | `/` con sesión abierta muestra el login en vez del panel | `app/page.tsx:4` |
| F38 | P3 | Tras registrar un movimiento de caja, el saldo de la proyección no cambia hasta recargar (el asiento se genera después) | `features/treasury` |
| F39 | P3 | No hay pantalla de alta de empleados ni de vínculo con usuario (la API de #57 existe) | `app/(dashboard)/payroll/page.tsx` |

(F33 no se usa: el "Saldo proyectado $0" del panel es de backend, B30.)

## Errores de BACKEND

Estado de los de la v4: **cerrados** B7, B8, B9, B10, B15, B16, B17, B21, B23, B24, B25, B26. **Parciales:** B4 (aporte fuera de operacionales ✅; costo de ventas sigue en 0 porque las compras van a existencias por clasificar y nadie las reclasifica: el backend lo advierte), B13 (sin 500, pero con la alerta fija de B27). **Abierto:** B18 (simulador CORFO "Silver 5%" sin datos).

Nuevos:

| # | Prioridad | Error | Archivo:línea |
|---|---|---|---|
| B27 | **P1** | `/compliance` muestra una alerta crítica fija ("Factura Folio #7743 de Proveedor 'Computación Spa'…") para cualquier empresa; además el cruce con el SII dice 0 documentos en el ERP con 12 cargados | `modules/compliance/application/service/AcuseReciboScheduler.java:35-39` |
| B28 | P2 | `Invoice` pone el vencimiento igual a la emisión cuando no viene: la tesorería da por vencidas las 8 facturas por cobrar y las 3 por pagar, mientras cuentas corrientes (a 30 días) dice vencido $0 | `modules/invoicing/domain/model/Invoice.java:121`; `TreasuryAiPredictorServiceImpl.java:116` |
| B29 | P2 | POS sin giro de la empresa: `DteEmissionValidationException` sale como 500 porque el manejador que la traduce a 422 solo cubre el paquete de integration_sii | `modules/integration_sii/infrastructure/adapter/in/rest/SiiRestExceptionHandler.java:28` |
| B30 | P2 | `GET /financial-shield/health`: `projectedBalance30Days` 0 (el panel dice "Saludable, $0") y `greenScore` 85 "PYME_SOSTENIBLE" sin ningún dato ambiental | `modules/financial_shield/application/service/FinancialShieldService.java:33-39`; `GreenCreditScoringService.java:37-41` |
| B31 | P3 | Cierre: los montos de las advertencias van sin formato ("$3858490.00") y la conciliación sigue "no verificada" aunque hay 2 movimientos sin conciliar (`readyToClose: true`) | `modules/period_close/application/service/PeriodCloseAuditorService.java:208` |

---

## Pedidos del PR #56 ("Necesito de otros agentes")

La rama `fix/contabilidad-oc-recibida` (B2) **no está en `origin`** al momento de auditar (`git ls-remote` vacío), así que sus dos pedidos quedan como pendientes en curso.

| Pedido | Estado | Evidencia |
|---|---|---|
| B1 front `/treasury`: quitar "(simulada)", mostrar `message` si `dataAvailable` es false, usar `inflows`/`outflows` | ✅ cubierto | Proyección real sin "(simulada)"; `AiPredictiveChart.tsx:37,53` |
| B1 front `/pos`: mostrar `boletaFolio` y los 400, 409 y 422 | ✅ cubierto | "Venta registrada · Boleta N° 1"; `app/(dashboard)/pos/page.tsx:79-104` |
| B1 front `/procurement`: `productId` del inventario y 409 al recibir | ✅ cubierto | La línea viaja con `productId: 1`; recepción mueve stock |
| B1 front conciliación: importar cartola CSV y "Sugerencias" con `/matches` | ✅ cubierto | Captura 11 |
| B2: factura de compra con OC recibida contra 210110 en vez de existencias por clasificar | ⏳ pendiente, en curso | La recepción ya acredita 210110 (#56), pero en `integracion` la factura de compra sigue debitando 110399; rama de B2 sin push |
| B2: flujo para marcar facturas como pagadas | ❌ pendiente | No implementado (solo propuesta). Un abono de cartola no se puede aplicar a la factura y la cuenta corriente no baja |
| B2 (opcional): cierre que cuente los movimientos `UNRECONCILED` | ⏳ pendiente, en curso | Con 2 movimientos sin conciliar el cierre sigue diciendo "Conciliación bancaria: no verificada" (`PeriodCloseAuditorService.java:208`); rama de B2 sin push |
| Dueño de invoicing: borrar `PosTransactionListener` | ❌ pendiente | Sigue en `modules/invoicing/application/listener/PosTransactionListener.java` |

---

## Capturas

`coordinacion/auditoria-front-5/`:

| Archivo | Muestra |
|---|---|
| `01-f29-con-ppm.png` | F29 con 563, 062 y total 1.019.900 |
| `02-estado-resultados.png` | Utilidad neta mayor que la bruta y margen 104,9% |
| `03-cuentas-corrientes.png` | Proveedor Sur dentro de "Clientes con saldo pendiente" |
| `04-cierre-con-advertencias.png` | "0 bloqueos · 2 advertencias" |
| `05-contador-f22-con-perfil.png` | F22 exacto con perfil creado en pantalla y advertencia Pro Pyme |
| `06-contador-f22-sin-perfil.png` | Sin perfil: botón "Crear perfil tributario" |
| `07-reportes-libro-compras.png` | Libro de compras sin caerse, con el RUT propio en cada fila |
| `08-ventas-fuera-de-rol.png` | Ventas en el libro diario: "No tienes acceso a esta sección" |
| `09-pos-boleta.png` | "Venta registrada · Boleta N° 1" |
| `10-orden-recibida.png` | Orden recibida con stock y cuenta por pagar |
| `11-conciliacion-cartola.png` | Cartola importada y "Sugerencias" |
| `12-panel-indicadores.png` | Panel con "Indicadores no disponibles" y el gráfico en diciembre |
| `13-salud-tributaria-alerta-fija.png` | Alerta "Folio #7743 Computación Spa" inventada |
| `14-tesoreria-vencidos.png` | Proyección real con todo "vencido" |
| `15-contador-tesoreria-conciliacion-403.png` | 403 crudo en la pestaña de conciliación de `/treasury` |

## Límites de esta auditoría

- PostgreSQL 16 en vez de 15 (igual que la v4). Flyway corrió completo sin intervención.
- Sin MinIO, SMTP, certificado ni token SII, Fintoc, clave de IA ni salida a mindicador.cl: lo que depende de ellos queda ❔ o se probó su respaldo.
- Los CAF (33 y 39) son de prueba, con el formato del SII y llave RSA local. La boleta del POS se pudo probar gracias al CAF 39 de prueba.
- RUT de empleados distintos de la v4 (los de la v4 tienen dígito verificador inválido y la API nueva los rechaza); los sueldos son los mismos.
- El perfil de la empresa (giro, acteco y comuna) se completó durante la prueba; la primera venta POS, antes de eso, respondió 500.
- No se ejecutaron acciones irreversibles (cerrar período, cerrar año).
- El recorrido del contador por las 43 páginas y el de ventas corrieron en paralelo con algunas acciones de ADMIN; todos los montos citados se tomaron en el mismo orden de la v4 (F29 antes de la venta POS).
