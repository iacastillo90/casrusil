# Auditoría funcional del front (v4): cierre de la ola 1, con foco en el contador

- **Rama:** `docs/auditoria-front-4`, desde `origin/integracion` en `5b4bc2d` (merge del PR #54, limpieza de la ola 1).
- **Fecha:** 2026-12-07.
- **Tipo:** solo lectura. No se modificó código. Este archivo y las capturas de `coordinacion/auditoria-front-4/` son lo único que se agrega.
- **Qué mide:** lo mismo que la v3 (si lo que muestra cada página es **correcto** contra un cálculo hecho a mano y si cada botón hace lo que dice), ahora con tres roles: las 43 páginas como **ADMIN** y como **ACCOUNTANT**, y las páginas de ventas y facturación como **SALES**. Cada página se compara con su estado en la v3.

## Resultado en una tabla

| Rol | Páginas | ✅ correctas | 🟡 | ❌ | ❔ | v3 (✅) | Cambio |
|---|---|---|---|---|---|---|---|
| ADMIN | 43 | **24 (55,8%)** | 14 | 1 | 4 | 14 (32,6%) | **+10 páginas** (+23,2 pts) |
| ACCOUNTANT, las 43 | 43 | **10 (23,3%)** | 22 | 7 | 4 | 2 (4,7%) | **+8 páginas** (+18,6 pts) |
| ACCOUNTANT, solo su menú | 20 | **6 (30,0%)** | 11 | 1 | 2 | 0 (0%) | +6 |
| SALES, su menú (ventas y facturación) | 7 | **3 (42,9%)** | 4 | 0 | 0 | 0 (0%) | +3 |

- En la v3 el contador y ventas eran expulsados al entrar (F1). **Eso está corregido**: los 3 roles entran, navegan y ven el menú de su rol. Por eso el salto del contador viene de 0 a 6 páginas correctas dentro de su menú.
- **Subieron 14 páginas** para ADMIN, **bajó 1** (`/reports`, que se cae al cambiar de libro; la v3 no probó ese cambio) y **28 siguen igual** en estado (varias de ellas mejoraron por dentro sin cambiar de categoría; ver la tabla por página).
- El contador queda más bajo que ADMIN por dos razones: las mismas 🟡 de contabilidad que ADMIN (estado de resultados, cuentas corrientes, F29 sin PPM, cierre que oculta advertencias) y **las páginas fuera de su rol**, que se abren por URL y muestran un error técnico en inglés, o peor, una lista vacía como si no hubiera datos (❌).

**Qué cuenta como correcto para una página fuera del rol:** que el acceso quede claramente bloqueado o explicado. Un "You don't have permission to access this resource" en inglés con un botón "Reintentar" que no sirve es 🟡. Una pantalla que muestra "No hay movimientos pendientes" cuando en realidad el backend respondió 403 es ❌, porque engaña.

---

## Pila usada

| Pieza | Valor |
|---|---|
| Backend | `bootJar` de `integracion` @ `5b4bc2d`, `java --enable-preview`, perfil `dev`, puerto **8120**, `app.cors.allowed-origins=http://localhost:3120` |
| Base | PostgreSQL 16 local, puerto 55420, base **vacía** `siierp_audit4` creada por Flyway (V1 a V14) |
| Redis | 6420. Ojo: `RedisConfig` lee `spring.redis.host/port` (no `spring.data.redis.*`); sin esas dos propiedades intenta `sii-redis:6379` |
| Front | `next dev -p 3120` con `BACKEND_INTERNAL_URL=http://localhost:8120` |
| Navegador | Chrome for Testing 158 con Playwright (scripts propios, fuera del repo). **Login real por el formulario** en cada recorrido |
| Fuera de la pila | MinIO, SMTP, certificado SII real, token SII, Fintoc, `GEMINI_API_KEY` válida y salida a mindicador.cl. Lo que depende de ellos se marca ❔ |

> **Hallazgo de arranque: corregido (B2).** El backend arranca sobre una base vacía sin tocar nada (en la v3 había que corregir `roles.permissions` a mano).

> **Nota de método.** Primero probé con la cookie de sesión puesta por API, sin pasar por el formulario: el front queda con el menú vacío ("Inicia sesión para ver tu menú") y el botón Sincronizar deshabilitado, porque `SessionGuard` solo valida si el store ya dice `isAuthenticated`. Un usuario real siempre pasa por el formulario, así que los recorridos que cuentan usan el login por formulario. Lo anoto porque el mismo efecto aparecería si la cookie sigue viva y el `localStorage` se borra (F21).

---

## Datos de prueba

Los mismos de la v3 (empresas, usuarios por rol, montos, productos y empleados). Única diferencia: **las fechas pasan de noviembre a diciembre de 2026**, el mes en curso, porque el panel calcula "ventas del mes" en el backend con la fecha de hoy y el F29, el balance y el estado de resultados abren en el mes actual. Los montos esperados no cambian.

| Tipo | Folio | Fecha | Contraparte | Neto | IVA | Total |
|---|---|---|---|---|---|---|
| Ventas 33 | 101 a 105 | 01 a 05-12 | Cliente Uno Ltda, Cliente Dos SpA | **8.830.000** | **1.677.700** | **10.507.700** |
| Compras 33 | 5001 a 5003 | 01, 03 y 05-12 | Proveedor Sur SA | **3.800.000** | **722.000** | **4.522.000** |

- Caja: 02-12 aporte de caja chica +500.000 · 03-12 útiles −45.990 · 04-12 movilización −12.500.
- Productos: SKU-001 100 u a $3.000 y salida de 25 · SKU-002 12 u a $30.000 · SKU-003 5 u a $120.000.
- Empleados (todavía por SQL: no hay alta, B15): Pedro Rojas $600.000 y Ana Soto $1.200.000, AFP Capital, Fonasa, indefinido.
- B: 1 venta folio 101, "SECRETO DE B", neto 9.999.000.
- Durante la prueba se agregaron: una venta importada folio 106 (neto 100.000), dos facturas **emitidas** desde `/invoices/new` (folios 201 por el contador y 202 por ventas, neto 300.000 cada una, con un CAF de prueba 201 a 210), dos boletas de honorarios y dos movimientos de caja.

### Resultados esperados (cálculo a mano)

| Concepto | Esperado | Obtenido v4 |
|---|---|---|
| F29: 538 / 520 / 089 / 503 | 1.677.700 / 722.000 / 955.700 / 8.830.000 | ✅ idénticos |
| F29: PPM con perfil Pro Pyme 0,25% | 0,25% × 8.930.000 = **22.325** | ❌ no aparece (no hay código 062) |
| F29: 151 retención honorarios | 15.250 + 7.625 = **22.875** | ✅ 22.875 |
| Libro diario | 11 asientos, debe = haber = **15.588.190**, caja con fechas 02, 03 y 04-12 | ✅ idéntico, fechas correctas |
| Balance | Caja 441.510 · Clientes 10.507.700 · IVA CF 722.000 · Proveedores 4.522.000 · IVA DF 1.677.700 | ✅ todas las cuentas |
| Cuentas corrientes | Cliente Uno 5.093.200 · Cliente Dos 5.414.500 · **Proveedor Sur 4.522.000** | 🟡 clientes ✅, proveedor ausente |
| Stock y valorización | 75 / 12 / 5 · **1.185.000** | ✅ |
| Nómina (dic-2026, IMM 553.553, tope gratificación 219.115) | Pedro líquido **607.200**; Ana gratificación 219.115, imponible 1.419.115, impuesto 8.291, líquido **1.140.624**; descuentos **421.291**, líquido **1.747.824** | ✅ idénticos al peso |
| F22 (14 D N°3, PPM 0,25%) | RLI 9.271.510 × 12,5% = **1.158.939**; PPM 22.075; a pagar **1.136.864** | ✅ idénticos |

La nómina esperada de la v3 usaba IMM 539.000; con la IMM vigente desde mayo (553.553, cargada por A4) el tope de gratificación sube a 219.115 y el líquido de Ana a 1.140.624. Recalculado a mano antes de mirar la pantalla.

---

## Fugas entre empresas (tabla crítica de la v3): todas cerradas

| # | Fuga v3 | v4 | Evidencia |
|---|---|---|---|
| C1 | B escribía facturas en A por la importación CSV | ✅ cerrada | El modal ya no envía `companyId` (`CsvImportModal.tsx:53`); el backend toma la empresa del JWT (`InvoiceImportController.java:66`) |
| C2 | B abría períodos de nómina en A con `X-Company-Id` | ✅ cerrada | Sesión B + `X-Company-Id: <A>` → el período queda con `company_id` de B |
| C3 | B leía órdenes de compra de A | ✅ cerrada | Sesión B: `GET /procurement/orders/<id de A>` → 404 |
| C4 | Flota global | ✅ cerrada | A y B ven 0 vehículos; `fleet.vehicles` tiene `company_id` |
| C5 | Score verde mezclado | ✅ cerrada | Cada empresa ve "Sin datos suficientes"; ya no aparece el 85 global |
| C6 | `GET /company/users` exponía `passwordHash` | ✅ cerrada | La respuesta trae `id, email, fullName, role, active` |
| C7 | 7 tablas sin `company_id` | ✅ cerrada | Las 7 tienen la columna en `information_schema` |

Además, una factura de B abierta desde A responde 404 y la pantalla dice "La factura solicitada no existe en tu empresa" (F11 cerrado).

---

## Tabla por página

Columnas: estado v3 (solo ADMIN, porque en la v3 el resto de los roles era ❌) → estado v4 por rol. **Tendencia:** ⬆ subió, ⬇ bajó, = igual (para ADMIN). "Fuera de rol" = el rol no tiene esa página en su menú.

| Ruta | v3 | ADMIN | ACCOUNTANT | SALES | Tend. | Qué se probó y qué dio | Causa / archivo |
|---|---|---|---|---|---|---|---|
| `/` | ✅ | ✅ | ✅ | ✅ | = | Sin sesión redirige a `/login` | n/a |
| `/login` | ✅ | ✅ | ✅ | ✅ | = | Login por formulario de los 3 roles; el JWT ya no viaja en el body (R10) | n/a |
| `/register` | ❔ | ✅ | ✅ | n/a | ⬆ | Registro por formulario → 200 y empresa creada. Después vuelve a `/login` **sin aviso de cuenta creada** y sin pasar por `/onboarding` | front (F22) |
| `/onboarding` | ❔ | ❔ | ❔ | n/a | = | Ya pide giro, acteco y comuna. El paso del certificado necesita un .p12 real | n/a |
| `/dashboard` | 🟡 | 🟡 | 🟡 | 🟡 | = | Ventas 10.507.700 ✓, IVA débito 1.677.700 ✓, ticket 2.101.540 ✓, Eco Score coherente ✓. Sigue **"Facturas pendientes 8 por $15.029.700"** (suma compras). **La barra de diciembre se dibuja sobre "Sep"** (captura 09). Encabezado: **UF $36.500, USD $980, UTM 0** presentados como de mindicador.cl, pero son los valores de respaldo fijos. SALES: el Escudo dice "Verificá el acceso…" (voseo) | backend `DashboardMetricsDto.java:77` (B8); front `SalesChart.tsx:44` (F17); backend `MindicadorAdapter.java:87` (B24) |
| `/invoices` | 🟡 | ✅ | ✅ | ✅ | ⬆ | Columna Libro (Venta/Compra), contraparte y RUT correctos en compras; importación CSV sin `companyId`; un folio duplicado se informa con el motivo. Detalle menor: los documentos importados del RCV dicen "Pendiente de envío" | front cerrado (F5, F6); backend B11 cerrado |
| `/invoices/[id]` | 🟡 | 🟡 | 🟡 | 🟡 | = | Emisor = Comercial Andes SpA ✓ (F4 cerrado); pestaña Contabilidad con el asiento correcto (D Clientes 1.190.000 / H IVA DF 190.000 / H Ventas 1.000.000) ✓; "Enviar al SII" → 422 con el motivo ("falta giro y acteco") ✓. **"Descargar PDF" no descarga**: react-pdf falla con "Font family not registered: Helvetica, sans-serif". A un documento **importado del RCV** (ya está en el SII) se le ofrece "Enviar al SII". SALES ve el botón y recibe "You don't have permission…" | front `InvoicePDF.tsx:12` (F16); front `invoices/[id]/page.tsx` (F18, F19) |
| `/invoices/new` | ❔ | ✅ | ✅ | 🟡 | ⬆ | Con un CAF de prueba (folios 201 a 210) el contador emitió el folio 201 y ventas el 202: neto 300.000, IVA 57.000, total 357.000, 1 solo POST. Para SALES, `GET /sii/caf` da 403 y la pantalla **oculta el aviso "No hay folios"**: sin CAF, ventas se enteraría recién al emitir | front (F20) |
| `/accounting/ledger` | 🟡 | ✅ | ✅ | fuera de rol 🟡 | ⬆ | 11 asientos, debe = haber = 15.588.190, caja con su fecha; "Exportar CSV" descarga `libro-diario.csv` | backend B3 y B5 cerrados |
| `/accounting/f29` | 🟡 | 🟡 | 🟡 | fuera de rol 🟡 | = (mejoró por dentro) | 538, 520, 089 y 503 exactos; 151 = 22.875 ✓; noviembre vacío ✓. **No calcula PPM** aunque la empresa tiene perfil con tasa 0,25%: el total a pagar queda en 997.575 en vez de 1.019.900 | backend `F29CalculatorService` sin PPM (B23) |
| `/accounting/balance` | 🟡 | ✅ | ✅ | fuera de rol 🟡 | ⬆ | Todas las cuentas esperadas; activos 15.471.210 = pasivos 6.199.700 + patrimonio 9.271.510. Las compras van a "Existencias por clasificar" y el cierre lo advierte | n/a |
| `/accounting/income` | 🟡 | 🟡 | 🟡 | fuera de rol 🟡 | = | **Ingresos operacionales 9.330.000** (incluye el aporte de caja chica de 500.000), costo de ventas 0, **margen neto 99,4%** | backend: caja INGRESO → resultado (B4 parcial); compras a existencias sin costo de ventas |
| `/accounting/partners` | 🟡 | 🟡 | 🟡 | fuera de rol 🟡 | = | Clientes ✓. **Sigue sin Proveedor Sur 4.522.000.** El vencimiento sigue igual a la emisión: todo lo de días anteriores aparece vencido. Suma también las facturas emitidas que aún no tienen asiento, aunque la página dice "calculados desde los asientos" | backend B7 abierto |
| `/accounting/audit` | ❔ | ❔ | ❔ | fuera de rol 🟡 | = | 409 "SII Token not found": el texto llega crudo en inglés | n/a |
| `/accounting/close` | ❌ | 🟡 | 🟡 | fuera de rol 🟡 | ⬆ | La auditoría ya es real (B6 cerrado): `readyToClose`, sin observaciones fijas. Pero el backend devuelve 2 **advertencias** ("Hay $3.858.490 en cuentas por clasificar…", "Conciliación bancaria: no verificada…") y **la pantalla dice "0 observaciónes · No se encontraron observaciones"** (captura 07). No se ejecutó el cierre (irreversible) | front `accounting/close` ignora `warnings` (F23) |
| `/accounting/annual-close` | 🟡 | 🟡 | 🟡 | fuera de rol 🟡 | = (mejoró por dentro) | Sin perfil: mensaje honesto ("pídele al administrador que la cargue") ✓, pero **no existe pantalla para crear el perfil** y el administrador tampoco puede. Con el perfil puesto por API el F22 sale exacto (captura 14). La advertencia de Pro Pyme del backend no se muestra | front (F10 parcial, F23); backend B10 parcial |
| `/accounting/assets` | ✅ | ✅ | ✅ | fuera de rol 🟡 | = | Sin activos; depreciación → 200 y aviso. Sigue sin botón de alta | n/a |
| `/banking` | ✅ | ✅ | ❌ fuera de rol | ❌ fuera de rol | = | ADMIN ✓. Contador y ventas: 403 en conexiones y movimientos, y la pantalla muestra **las secciones vacías sin decir nada** | front (F24) |
| `/banking/reconciliation` | ❔ | ✅ | ❌ fuera de rol | ❌ fuera de rol | ⬆ | "Sincronizar Bancos" ahora avisa "No hay bancos conectados" (F13 cerrado). Contador: **"Movimientos por conciliar (0) · No hay movimientos pendientes"** con 403 detrás (captura 10) | front (F24) |
| `/compliance` | 🟡 | 🟡 | 🟡 | fuera de rol 🟡 | = | Sigue 500, incluso con perfil tributario. El log muestra una tarea paralela que falla e interrumpe las consultas JDBC de las otras ("Closed by interrupt") | backend `ComplianceController` (B13) |
| `/crm/leads` | ✅ | ✅ | 🟡 fuera de rol | ✅ | = | ADMIN y SALES crean leads ✓. Contador: 403 crudo en inglés | front (F24) |
| `/crm/quotes` | ✅ | ✅ | 🟡 fuera de rol | ✅ | = | Cotización 2 × 150.000 → 300.000 en borrador ✓ | front (F24) |
| `/documents` | ❔ | ❔ | ❔ | fuera de rol 🟡 | = | Lista vacía ✓; la subida necesita MinIO | n/a |
| `/employee` | ❌ | 🟡 | 🟡 | 🟡 | ⬆ | Ya no oculta el 404: "Tu usuario no está vinculado a una ficha de empleado" (F8 cerrado). Sigue sin forma de vincular un empleado a un usuario. Contador y ventas: 403 crudo | backend B15 |
| `/energy` | ✅ | ✅ | 🟡 fuera de rol | 🟡 fuera de rol | = | Vacío y coherente para A | front (F24) |
| `/fees` | 🟡 | 🟡 | 🟡 | fuera de rol 🟡 | = | Boleta 100.000 → retención 15.250, líquido 84.750 ✓. Una fila con encabezado de folio no reconocido se guarda con **folio 0** | backend `FeeReceiptParser.java` (B9) |
| `/fleet` | ❌ | ✅ | 🟡 fuera de rol | 🟡 fuera de rol | ⬆ | 0 vehículos para A y para B (C4 cerrado) | n/a |
| `/inventory` | ✅ | ✅ | 🟡 fuera de rol | 🟡 fuera de rol | = | Stock y valorización 1.185.000 ✓. Fuera de rol muestra igual los botones Entrada, Salida y Nuevo producto | front (F24) |
| `/mrp` | ✅ | ✅ | ❌ fuera de rol | ❌ fuera de rol | = | ADMIN ✓. Contador y ventas: 403 y las pestañas vacías sin aviso | front (F24) |
| `/payroll` | 🟡 | ✅ | 🟡 fuera de rol | 🟡 fuera de rol | ⬆ | Abrir período (UF 39.731,79 / UTM 69.751), calcular: líquidos 607.200 y 1.140.624, descuentos 421.291 exactos (captura 06). Previred descarga `previred_2026_12.txt` | backend B14 cerrado |
| `/pos` | 🟡 | 🟡 | 🟡 fuera de rol | 🟡 | = | Venta registrada ✓, pero **el stock no baja** (SKU-001 sigue en 75) y no hay boleta ni asiento. Contador: "el terminal sigue operativo" aunque no es su módulo | backend B16 |
| `/procurement` | ✅ | ✅ | 🟡 fuera de rol | 🟡 fuera de rol | = | Orden 50 × 2.800 → 140.000 en borrador ✓ | front (F24) |
| `/projects` | ✅ | ✅ | 🟡 fuera de rol | 🟡 fuera de rol | = | Vacía; avisa que no hay P&L | front (F24) |
| `/reports` | ✅ | ❌ | ❌ | fuera de rol ❌ | ⬇ | Libro de ventas correcto al entrar. **Al cambiar a "Libro de compras" la página se cae**: "Runtime TypeError: Eo is not a function" en `PDFDownloadButton` (captura 05). La v3 no probó el cambio de libro | front `components/ui/pdf-download-button.tsx:15` (F16) |
| `/settings` | 🟡 | ✅ | ❌ fuera de rol | ❌ fuera de rol | ⬆ | Roles con su nombre (Contador, Tesorero, RR.HH., Ventas, Operaciones, Auditor, Usuario) ✓ (F7 cerrado); sin `passwordHash` ✓. Contador y ventas: **"Perfil Incompleto"** con un formulario editable vacío y "Error al cargar configuración", aunque el perfil está completo (captura 11) | front (F24) |
| `/settings/company` | 🟡 | ✅ | ❌ fuera de rol | ❌ fuera de rol | ⬆ | Pide giro, acteco y comuna; al guardar el aviso "Perfil Incompleto" desaparece (F9 cerrado) | front (F24) |
| `/sii` | 🟡 | 🟡 | 🟡 | fuera de rol 🟡 | = (mejoró por dentro) | "Forzar Sincronización" y el botón del encabezado ya muestran el error real ("No se pudo sincronizar… PKCS12") (F2 y F3 cerrados). Pero las tarjetas siguen diciendo **"Última sincronización: hace un momento"** tras un intento fallido | front `SyncStatusDashboard.tsx` (F25) |
| `/sii/audit` | ❔ | ❔ | ❔ | fuera de rol 🟡 | = | 409 sin token SII | n/a |
| `/sii/caf` | ❔ | ✅ | ✅ | fuera de rol 🟡 | ⬆ | El contador cargó un CAF con formato SII (RSASK PKCS#1 fuera de `<CAF>`): rango 201–210, actual 201, 10 disponibles | n/a |
| `/sustainability` | 🟡 | 🟡 | ✅ fuera de rol | ✅ fuera de rol | = | Eco-Score "Sin datos suficientes", ahora igual que el panel ✓. Sigue el simulador CORFO **"Silver, 5% de rebaja fiscal"** sin ningún dato ambiental. Fuera de rol: "Datos no disponibles", claro y en español | backend B18 |
| `/treasury` | ❌ | 🟡 | 🟡 | 🟡 fuera de rol | ⬆ | Movimientos con fecha correcta ✓; registrar movimiento ✓ (también el contador). La proyección ahora dice **"simulada"** y advierte no usarla (F14 cerrado), pero los montos siguen fijos ($15.000.000 / $9.500.000). La categoría aparece como `OTHER` | backend B17; front (F26) |
| `/wms` | ✅ | ✅ | ❌ fuera de rol | ❌ fuera de rol | = | ADMIN ✓. Fuera de rol: pestañas vacías sin aviso | front (F24) |
| `/portal` | ✅ | ✅ | 🟡 fuera de rol | 🟡 fuera de rol | = | Lista vacía; "Nuevo pedido" abre | front (F24) |

En todas las páginas, SALES recibe 403 de `GET /sii/status` (el encabezado lo consulta para cualquier rol). No se ve en pantalla, pero suma un error de consola por página (127 en el recorrido de SALES).

**IA:** el chat, la recomendación de cierre y el análisis de documentos siguen ❔ (sin clave válida). La recomendación de cierre ya no muestra el error crudo del proveedor (R12): dice "Sin observaciones bloqueantes".

---

## Qué subió, qué bajó, qué sigue igual (ADMIN)

**Subieron (14):** `/register` (❔→✅), `/invoices` (🟡→✅), `/invoices/new` (❔→✅), `/accounting/ledger` (🟡→✅), `/accounting/balance` (🟡→✅), `/accounting/close` (❌→🟡), `/banking/reconciliation` (❔→✅), `/employee` (❌→🟡), `/fleet` (❌→✅), `/payroll` (🟡→✅), `/settings` (🟡→✅), `/settings/company` (🟡→✅), `/sii/caf` (❔→✅), `/treasury` (❌→🟡).

**Bajó (1):** `/reports` (✅→❌), porque esta vez se probó el cambio a libro de compras y la página se cae.

**Siguen igual (28):** 13 siguen ✅ (`/`, `/login`, `/accounting/assets`, `/banking`, `/crm/leads`, `/crm/quotes`, `/energy`, `/inventory`, `/mrp`, `/procurement`, `/projects`, `/wms`, `/portal`); 11 siguen 🟡 (`/dashboard`, `/invoices/[id]`, `/accounting/f29`, `/accounting/income`, `/accounting/partners`, `/accounting/annual-close`, `/compliance`, `/fees`, `/pos`, `/sii`, `/sustainability`); 4 siguen ❔ (`/onboarding`, `/accounting/audit`, `/documents`, `/sii/audit`). De las 🟡, mejoraron por dentro sin llegar a ✅: F29 (IVA exacto, falta PPM), F22 (cálculo exacto, falta la pantalla de perfil) y `/sii` (ya muestra el error).

## El rol de contador, en concreto

Lo que un contador puede hacer hoy de punta a punta: entrar, ver su menú (Panel, Facturas, Honorarios, Salud tributaria, F29, Folios, Sincronización, Libro diario, Balance, Resultados, Cuentas corrientes, Activos, Cierres, Cierre anual, Flujo de caja, Auditoría, Documentos, Reportes), cargar un CAF, emitir una factura, revisar el libro diario y el balance (cuadrados), ver el F29 con el IVA exacto, auditar el cierre del mes, registrar un movimiento de caja y exportar el libro diario.

Lo que todavía no le sirve:
1. **F29 sin PPM** (B23): el total a pagar sale bajo para cualquier empresa con tasa PPM.
2. **Estado de resultados con margen de 99,4%** (B4): sin costo de ventas y con el aporte de caja como ingreso operacional.
3. **Cuentas corrientes sin proveedores y con todo vencido** (B7).
4. **El cierre oculta las advertencias del backend** (F23): dice "0 observaciones" cuando hay $3.858.490 por clasificar.
5. **F22 sin pantalla de perfil tributario** (B10 / F10): el mensaje lo manda al administrador, que tampoco puede.
6. **Reportes se cae al cambiar de libro** y **el PDF de la factura no se genera** (F16).
7. Si entra por URL a una página que no es suya, ve errores en inglés o pantallas vacías que parecen reales (F24).

---

## Errores de FRONT (para corregir de inmediato)

Estado de los de la v3: **F1 a F15**.

| # v3 | Estado v4 | Nota |
|---|---|---|
| F1 SessionGuard expulsa a todo no-ADMIN | ✅ cerrado | Contador y ventas navegan las 43 páginas sin ser expulsados |
| F2 Éxito falso en Sincronizar del encabezado | ✅ cerrado | Muestra el mensaje del backend |
| F3 "Forzar Sincronización" ignora `success:false` | ✅ cerrado | Ídem (queda F25) |
| F4 Emisor = contraparte | ✅ cerrado | |
| F5 Compras y ventas mezcladas | ✅ cerrado | Columna Libro |
| F6 Importación envía `companyId` | ✅ cerrado | |
| F7 Roles como "Visualizador" | ✅ cerrado | |
| F8 `/employee` oculta el 404 | ✅ cerrado | |
| F9 "Perfil Incompleto" no se refresca; faltan giro, acteco y comuna | ✅ cerrado | |
| F10 F22 remite a una pantalla inexistente | 🟡 parcial | Texto honesto, pero la pantalla sigue sin existir |
| F11 Factura ajena → "revisa tu conexión" | ✅ cerrado | |
| F12 Eco-Score 0 contra 50 | ✅ cerrado | |
| F13 "Sincronizar Bancos" sin aviso | ✅ cerrado | |
| F14 Proyección de tesorería sin decir que es simulada | ✅ cerrado | Montos fijos siguen (B17) |
| F15 429 en `/auth/me` al navegar rápido | ✅ cerrado | 0 respuestas 429 en 3 recorridos de 44 páginas |

Nuevos:

| # | Prioridad | Error | Archivo:línea |
|---|---|---|---|
| F16 | **P1** | react-pdf roto: el PDF de la factura no se genera ("Font family not registered: Helvetica, sans-serif") y `/reports` se cae al cambiar de libro ("Eo is not a function") | `features/invoicing/components/InvoicePDF.tsx:12`; `components/ui/pdf-download-button.tsx:15`; `app/(dashboard)/reports/page.tsx:76` |
| F17 | P1 | El gráfico "Resumen de Ventas" dibuja la barra de diciembre sobre "Sep" (y la de noviembre sobre "Ago"); el backend entrega `Dic: 11.340.700` | `features/dashboard/components/SalesChart.tsx:44` |
| F18 | P1 | Se ofrece "Enviar al SII" para documentos importados del RCV (compras recibidas y ventas ya declaradas) | `app/(dashboard)/invoices/[id]/page.tsx` |
| F19 | P2 | Botones de acciones que el rol no puede hacer (Enviar al SII para SALES; Entrada, Salida, Abrir período… fuera de rol) llevan a un 403 | varias páginas |
| F20 | P2 | Para SALES, el 403 de `/sii/caf` oculta el aviso "No hay folios" en `/invoices/new` | `features/invoicing/components/InvoiceForm.tsx` |
| F21 | P2 | Con cookie válida y store vacío, el menú queda en "Inicia sesión para ver tu menú": `SessionGuard` no llama a `/auth/me` si `isAuthenticated` es falso | `components/layout/SessionGuard.tsx:42-46` |
| F22 | P2 | Tras registrarse, vuelve a `/login` sin aviso y sin pasar por `/onboarding` | `app/(auth)/register` |
| F23 | **P1** | El cierre de período y el F22 descartan `warnings` del backend: "0 observaciones" con 2 advertencias reales | `app/(dashboard)/accounting/close/page.tsx`; `accounting/annual-close/page.tsx` |
| F24 | **P1** | No hay guardia de ruta por rol: por URL se abren páginas ajenas. Muestran el 403 crudo en inglés con "Reintentar", o **listas vacías que parecen reales** (`/banking`, `/banking/reconciliation`, `/mrp`, `/wms`) o "Perfil Incompleto" falso (`/settings`, `/settings/company`) | `config/routes.ts` (los roles ya están) + layout del dashboard |
| F25 | P2 | `/sii`: "Última sincronización: hace un momento" después de un intento fallido | `features/sii/components/SyncStatusDashboard.tsx` |
| F26 | P3 | Textos: "observaciónes", "liquidaciónes", "Verificá" (voseo), categoría `OTHER` en tesorería | `accounting/close`, `payroll`, `dashboard`, `treasury` |
| F27 | P3 | El encabezado consulta `/sii/status` para todos los roles: 403 en cada página para SALES | `components/layout/Header.tsx` |

## Errores de BACKEND (para las rondas siguientes)

Estado de los de la v3: **cerrados** B1 (C1–C7), B2, B3, B5, B6, B11, B12, B14, B19, B20, B22. **Parciales:** B4 (el F29 ya sale de asientos reales; el aporte de caja sigue como ingreso operacional), B10 (perfil por API, sin pantalla). **Abiertos:** B7, B8, B9, B13, B15, B16, B17, B18, B21 (sin Redis, `/integration/indicators/today` sigue en 500: lo vi en el primer recorrido, antes de configurar Redis).

Nuevos:

| # | Ronda | Error | Archivo:línea |
|---|---|---|---|
| B23 | P2 | El F29 no incluye PPM aunque la empresa tenga perfil con tasa (Pro Pyme 0,25%): falta el código 062 y el total a pagar queda bajo | `F29CalculatorService` |
| B24 | P4 | Si mindicador.cl no responde, los indicadores devuelven valores fijos (UF 36.500, USD 980, UTM 0) con `source: "mindicador.cl"`, y el encabezado los muestra como reales | `MindicadorAdapter.java:87` |
| B25 | infra | `RedisConfig` lee `spring.redis.*` (propiedad antigua) y por defecto apunta a `sii-redis:6379`; con `spring.data.redis.*` no conecta | `shared/infrastructure/cache/RedisConfig.java:44-51` |
| B26 | P2 | Cuentas corrientes suma facturas emitidas que aún no tienen asiento (folios 201 y 202), contra lo que dice la página | `PartnerLedgerListener` |

## Capturas

`coordinacion/auditoria-front-4/`:

| Archivo | Muestra |
|---|---|
| `01-contador-panel.png` | El contador dentro del panel, con su menú (en la v3 era expulsado) |
| `02-f29.png` | F29 de diciembre: 538, 520, 089 y 503 exactos |
| `03-libro-diario.png` | 11 asientos, 15.588.190, fechas de caja correctas |
| `04-facturas.png` | Columna Libro y contrapartes de compras |
| `05-reportes-compras-error.png` | `/reports` caído al cambiar a libro de compras |
| `06-nomina.png` | Nómina exacta al peso |
| `07-cierre-sin-advertencias.png` | "0 observaciones" con 2 advertencias del backend |
| `08-tesoreria-simulada.png` | Proyección marcada como simulada, montos fijos |
| `09-grafico-ventas-desfasado.png` | Barra de diciembre sobre "Sep"; indicadores de respaldo en el encabezado |
| `10-contador-conciliacion-vacia.png` | Contador: "No hay movimientos pendientes" con 403 detrás |
| `11-contador-configuracion.png` | Contador: "Perfil Incompleto" falso |
| `12-ventas-emite-factura.png` | Ventas emite el folio 202 |
| `13-cuentas-corrientes.png` | Clientes correctos, sin proveedores |
| `14-contador-f22.png` | F22 exacto con el perfil cargado por API |

## Límites de esta auditoría

- PostgreSQL 16 en vez de 15. Flyway corrió completo sin intervención.
- Sin MinIO, SMTP, certificado ni token SII, Fintoc, clave de IA ni salida a mindicador.cl: lo que depende de ellos es ❔ (o se marca el comportamiento de respaldo).
- Fechas de los datos movidas a diciembre (mes en curso); montos idénticos a la v3.
- Los empleados se insertaron por SQL (no hay alta). El perfil tributario se cargó por API, porque no hay pantalla.
- El CAF es de prueba (llave RSA generada localmente), con el formato del SII. La emisión llega hasta el folio asignado; el envío al SII no se puede probar sin certificado.
- No se ejecutaron acciones irreversibles (cerrar período, cerrar año).
- SALES se revisó en sus 7 páginas de ventas y facturación. Su recorrido de las 43 está en los datos del recorrido, pero no entra en el porcentaje.
