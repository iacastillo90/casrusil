# Matriz de permisos por API — SII-ERP

Generado: 2026-12-14T10:04:39.656Z
Backend: http://localhost:8300
Empresa: 52133df6-93d2-4659-860e-1049d0ebc4cd

## Setup

- Empresa E2E: `QA E2E 1797242675171` / RUT `E2E-1797242675171`
- ADMIN: `qa-admin-1797242675171@example.com`
- ACCOUNTANT: `qa-accountant-1797242675171@example.com`
- TREASURER: `qa-treasurer-1797242675171@example.com`
- SALES: `qa-sales-1797242675171@example.com`
- OPERATIONS: `qa-operations-1797242675171@example.com`
- HR: `qa-hr-1797242675171@example.com`
- AUDITOR: `qa-auditor-1797242675171@example.com`
- USER: `qa-user-1797242675171@example.com`
- B2B_CLIENT: `qa-b2b_client-1797242675171@example.com`
- B2B_CLIENT: `qa-b2b_client-1797242675171@example.com`

## Matriz rol × endpoint

Celdas: ✅ status = coincide con lo esperado; ❌ status = discrepancia; — = rol no creado.

| Endpoint | ADMIN | ACCOUNTANT | TREASURER | SALES | OPERATIONS | HR | AUDITOR | USER | B2B_CLIENT |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| GET /invoices/{id} (UUID aleatorio) | ✅ 404 | ✅ 404 | ✅ 403 | ✅ 404 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 |
| GET /sii/caf | ✅ 200 | ✅ 200 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 |
| GET /sii/status | ✅ 200 | ✅ 200 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 |
| GET /accounting/entries | ✅ 200 | ✅ 200 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 |
| GET /payroll/employee/payslips | ✅ 404 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 404 | ✅ 403 | ✅ 404 | ✅ 403 |
| GET /actuator/metrics | ✅ 200 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 |
| POST /ai/conversations | ✅ 200 | ✅ 200 | ✅ 200 | ✅ 200 | ✅ 403 | ✅ 403 | ✅ 200 | ✅ 403 | ✅ 403 |
| GET /notifications/preferences | ✅ 200 | ✅ 200 | ✅ 200 | ✅ 200 | ✅ 200 | ✅ 200 | ✅ 200 | ✅ 200 | ✅ 200 |
| GET /b2b/orders/my-orders | ✅ 200 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 200 |
| POST /accounting/entries | ✅ 201 | ✅ 201 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 |
| GET /accounting/entries/{id} | ✅ 200 | ✅ 200 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 |
| PUT /accounting/entries/{id} | ✅ 200 | ✅ 200 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 |
| POST /accounting/entries/{id}/reverse | ✅ 201 | ✅ 201 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 |
| GET /accounting/balance-8-columns | ✅ 200 | ✅ 200 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 |
| PUT /annual-close/tax-profile | ✅ 200 | ✅ 200 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 |
| GET /annual-close/tax-profile | ✅ 200 | ✅ 200 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 |
| POST /accounting/ledger/partners/payments | ✅ 201 | ✅ 201 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 | ✅ 403 |

## Resultado

Sin discrepancias en los endpoints probados.

## Notas de la matriz

- **B2B_CLIENT** ya existe en UserRole y se crea por POST /sso/users; el endpoint B2B se prueba con su token.
- **payroll / USER**: el endpoint permite USER y ahora resuelve el empleado desde el usuario autenticado; solo devuelve sus liquidaciones (test backend PayrollPayslipIsolationTest). La fila USER de MAPA-FUNCIONAL.md estaba desactualizada.
- **actuator / ADMIN**: metrics está expuesto en application.properties y protegido por ADMIN; responde 200.
- **Contabilidad y perfil tributario (PR #52)**: ALLOW exige el status de éxito exacto (201 al crear o reversar, 200 al leer o editar). GET/PUT /accounting/entries/{id} usan un asiento real creado por ADMIN; el reverse crea un asiento nuevo por llamada. GET /annual-close/tax-profile corre después del PUT.
- **invoices / ALLOW (400)**: UUID inexistente; lo relevante es que no sea 403.
- **B2B aislamiento**: OK: cada cliente ve solo su orden (A=cea836bb-a3e2-4e0f-9079-e2eaed39d33f, B=fc00b1d8-9605-4141-b9c9-6bac66c4c8a0).

## B2B_CLIENT

UserRole incluye B2B_CLIENT. CustomerOrderService filtra por customerId y el test E2E crea dos clientes con una orden cada uno; cada GET /b2b/orders/my-orders devuelve solo la propia.
