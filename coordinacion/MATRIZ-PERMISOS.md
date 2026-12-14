# Matriz de permisos rol × endpoint

> Regenerada por D10 (2026-12-14) desde el código de `integracion` (7b45710c, con PR 74 y 84).
> Fuente: anotaciones `@PreAuthorize` efectivas (método sobre clase) y `SecurityConfig`.
> `PermissionMatrixTest` recorre los handlers reales con MockMvc y los 8 roles probados con token real,
> y `documentedMatrixMatchesCode` **falla si esta tabla deja de coincidir con el código**.

**Leyenda:** `P` = público; `A` = autenticado sin rol específico; `S` = permitido; `—` = denegado.
La columna Controller indica `Clase#método` (las líneas cambian con cada PR).

**Roles probados con token real:** ADMIN, ACCOUNTANT, TREASURER, HR, SALES, OPERATIONS, AUDITOR, USER.
`B2B_CLIENT` ya existe en `UserRole`; `TECHNICIAN` aparece en `@PreAuthorize` de energía pero **no existe en `UserRole`**.
Esas dos columnas son informativas (derivadas de la anotación) y el test no las compara.

**Fuera de la tabla:** los controladores de energía con `@ConditionalOnProperty(app.features.energy-admin.enabled)`
(mantenimiento, metadatos de cargadores, reportes de energía, pricing, OCPP remoto) no se registran con el flag apagado,
que es el valor por omisión; con el flag apagado responden 404. El módulo `user` y `SII-ERP-B2B-SERVICE` se retiraron en P6.

| # | Método | Endpoint | Controller | ADMIN | ACCOUNTANT | TREASURER | HR | SALES | OPERATIONS | AUDITOR | USER | B2B_CLIENT | TECHNICIAN |
|---:|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 1 | GET | `/api/v1/accounting/accounts` | `AccountingController#getAccounts` | S | S | — | — | — | — | — | — | — | — |
| 2 | POST | `/api/v1/accounting/accounts` | `AccountingController#createAccount` | S | S | — | — | — | — | — | — | — | — |
| 3 | GET | `/api/v1/accounting/accounts/tree` | `AccountingController#getAccountTree` | S | S | — | — | — | — | — | — | — | — |
| 4 | GET | `/api/v1/accounting/audit/sii-mirror` | `SiiAuditController#getSiiMirrorReport` | S | S | — | — | — | — | S | — | — | — |
| 5 | POST | `/api/v1/accounting/audit/sii-sync` | `SiiAuditController#forceSiiSync` | S | S | — | — | — | — | S | — | — | — |
| 6 | GET | `/api/v1/accounting/balance-8-columns` | `AccountingController#getEightColumnBalance` | S | S | — | — | — | — | — | — | — | — |
| 7 | GET | `/api/v1/accounting/balance-sheet` | `AccountingController#getBalanceSheet` | S | S | — | — | — | — | — | — | — | — |
| 8 | GET | `/api/v1/accounting/entries` | `AccountingController#getEntries` | S | S | — | — | — | — | — | — | — | — |
| 9 | POST | `/api/v1/accounting/entries` | `AccountingController#createManualEntry` | S | S | — | — | — | — | — | — | — | — |
| 10 | GET | `/api/v1/accounting/entries/by-invoice/{invoiceId}` | `AccountingController#getEntriesByInvoice` | S | S | — | — | S | — | — | — | — | — |
| 11 | GET | `/api/v1/accounting/entries/{entryId}` | `AccountingController#getEntry` | S | S | — | — | — | — | — | — | — | — |
| 12 | PUT | `/api/v1/accounting/entries/{entryId}` | `AccountingController#updateManualEntry` | S | S | — | — | — | — | — | — | — | — |
| 13 | POST | `/api/v1/accounting/entries/{entryId}/reverse` | `AccountingController#reverseManualEntry` | S | S | — | — | — | — | — | — | — | — |
| 14 | GET | `/api/v1/accounting/f29` | `AccountingController#calculateF29` | S | S | — | — | — | — | — | — | — | — |
| 15 | GET | `/api/v1/accounting/ledger/partners` | `PartnerLedgerController#getSummaries` | S | S | — | — | — | — | — | — | — | — |
| 16 | POST | `/api/v1/accounting/ledger/partners/payments` | `PartnerLedgerController#registerPayment` | S | S | — | — | — | — | — | — | — | — |
| 17 | GET | `/api/v1/accounting/ledger/partners/{rut}/movements` | `PartnerLedgerController#getMovements` | S | S | — | — | — | — | — | — | — | — |
| 18 | GET | `/api/v1/accounting/ledger/{accountCode}` | `AccountingController#getLedger` | S | S | — | — | — | — | — | — | — | — |
| 19 | POST | `/api/v1/accounting/opening-balance` | `AccountingController#setOpeningBalance` | S | S | — | — | — | — | — | — | — | — |
| 20 | POST | `/api/v1/accounting/opening-balance/upload` | `AccountingController#uploadOpeningBalance` | S | S | — | — | — | — | — | — | — | — |
| 21 | POST | `/api/v1/accounting/periods/close` | `AccountingController#closePeriod` | S | S | — | — | — | — | — | — | — | — |
| 22 | GET | `/api/v1/accounting/periods/closed` | `AccountingController#getClosedPeriods` | S | S | — | — | — | — | — | — | — | — |
| 23 | GET | `/api/v1/accounting/periods/{period}/status` | `AccountingController#getPeriodStatus` | S | S | — | — | — | — | — | — | — | — |
| 24 | POST | `/api/v1/accounting/reclassifications` | `ReclassificationController#reclassify` | S | S | — | — | — | — | — | — | — | — |
| 25 | GET | `/api/v1/accounting/reclassifications/pending` | `ReclassificationController#pending` | S | S | — | — | — | — | — | — | — | — |
| 26 | POST | `/api/v1/accounting/reclassifications/{entryId}/reverse` | `ReclassificationController#reverse` | S | S | — | — | — | — | — | — | — | — |
| 27 | GET | `/api/v1/accounting/reports/income-statement` | `AccountingController#getIncomeStatement` | S | S | — | — | — | — | — | — | — | — |
| 28 | POST | `/api/v1/ai/conversations` | `AiAssistantController#startConversation` | S | S | S | — | S | — | S | — | — | — |
| 29 | POST | `/api/v1/ai/conversations/{conversationId}/actions/{actionId}/approve` | `AiAssistantController#approveAction` | S | S | S | — | S | — | S | — | — | — |
| 30 | POST | `/api/v1/ai/conversations/{conversationId}/actions/{actionId}/reject` | `AiAssistantController#rejectAction` | S | S | S | — | S | — | S | — | — | — |
| 31 | POST | `/api/v1/ai/conversations/{conversationId}/messages` | `AiAssistantController#sendMessage` | S | S | S | — | S | — | S | — | — | — |
| 32 | POST | `/api/v1/ai/knowledge` | `KnowledgeBaseController#uploadKnowledge` | S | — | — | — | — | — | — | — | — | — |
| 33 | GET | `/api/v1/ai/knowledge/search` | `KnowledgeBaseController#search` | S | — | — | — | — | — | — | — | — | — |
| 34 | POST | `/api/v1/annual-close/f22/calculate/{fiscalYear}` | `AnnualCloseController#calculateF22` | S | S | — | — | — | — | — | — | — | — |
| 35 | GET | `/api/v1/annual-close/tax-profile` | `AnnualCloseController#getTaxProfile` | S | S | — | — | — | — | — | — | — | — |
| 36 | PUT | `/api/v1/annual-close/tax-profile` | `AnnualCloseController#saveTaxProfile` | S | S | — | — | — | — | — | — | — | — |
| 37 | GET | `/api/v1/audit/alerts` | `AuditController#getAllAlerts` | S | — | — | — | — | — | S | — | — | — |
| 38 | GET | `/api/v1/audit/duplicates` | `AuditController#getDuplicates` | S | — | — | — | — | — | S | — | — | — |
| 39 | GET | `/api/v1/audit/reconciliation` | `AuditController#getTaxReconciliation` | S | — | — | — | — | — | S | — | — | — |
| 40 | GET | `/api/v1/audit/report` | `AuditController#generateReport` | S | — | — | — | — | — | S | — | — | — |
| 41 | GET | `/api/v1/audit/suspicious` | `AuditController#getSuspicious` | S | — | — | — | — | — | S | — | — | — |
| 42 | POST | `/api/v1/auth/companies` | `AuthController#createCompany` | A | A | A | A | A | A | A | A | A | A |
| 43 | POST | `/api/v1/auth/invitations/accept` | `InvitationController#accept` | P | P | P | P | P | P | P | P | P | P |
| 44 | POST | `/api/v1/auth/invitations/validate` | `InvitationController#validate` | P | P | P | P | P | P | P | P | P | P |
| 45 | POST | `/api/v1/auth/login` | `AuthController#login` | P | P | P | P | P | P | P | P | P | P |
| 46 | POST | `/api/v1/auth/logout` | `AuthController#logout` | P | P | P | P | P | P | P | P | P | P |
| 47 | GET | `/api/v1/auth/me` | `AuthController#me` | A | A | A | A | A | A | A | A | A | A |
| 48 | POST | `/api/v1/auth/register` | `AuthController#register` | P | P | P | P | P | P | P | P | P | P |
| 49 | POST | `/api/v1/auth/switch-company` | `AuthController#switchCompany` | A | A | A | A | A | A | A | A | A | A |
| 50 | POST | `/api/v1/b2b/orders` | `CustomerOrderController#createOrder` | S | — | — | — | — | — | — | — | S | — |
| 51 | GET | `/api/v1/b2b/orders/my-orders` | `CustomerOrderController#myOrders` | S | — | — | — | — | — | — | — | S | — |
| 52 | POST | `/api/v1/b2b/orders/{id}/pay` | `CustomerOrderController#payOrder` | S | — | — | — | — | — | — | — | S | — |
| 53 | GET | `/api/v1/banking/connections` | `BankingSyncController#getConnections` | S | — | S | — | — | — | — | — | — | — |
| 54 | POST | `/api/v1/banking/connections` | `BankingSyncController#connectBank` | S | — | S | — | — | — | — | — | — | — |
| 55 | POST | `/api/v1/banking/sync` | `BankingSyncController#syncTransactions` | S | — | S | — | — | — | — | — | — | — |
| 56 | GET | `/api/v1/banking/transactions` | `BankingSyncController#getTransactions` | S | — | S | — | — | — | — | — | — | — |
| 57 | POST | `/api/v1/banking/transactions/import` | `BankingSyncController#importStatement` | S | — | S | — | — | — | — | — | — | — |
| 58 | POST | `/api/v1/banking/transactions/{id}/ignore` | `BankingSyncController#ignoreTransaction` | S | — | S | — | — | — | — | — | — | — |
| 59 | GET | `/api/v1/banking/transactions/{id}/matches` | `BankingSyncController#findMatches` | S | — | S | — | — | — | — | — | — | — |
| 60 | POST | `/api/v1/banking/transactions/{id}/reconcile` | `BankingSyncController#reconcileTransaction` | S | — | S | — | — | — | — | — | — | — |
| 61 | POST | `/api/v1/company/onboarding` | `CompanyOnboardingController#saveCompanyData` | S | — | — | — | — | — | — | — | — | — |
| 62 | GET | `/api/v1/company/onboarding/certificate` | `CompanyOnboardingController#getCertificate` | S | — | — | — | — | — | — | — | — | — |
| 63 | POST | `/api/v1/company/onboarding/certificate` | `CompanyOnboardingController#uploadCertificate` | S | — | — | — | — | — | — | — | — | — |
| 64 | GET | `/api/v1/company/profile` | `CompanyController#getProfile` | S | S | — | — | S | — | — | — | — | — |
| 65 | PUT | `/api/v1/company/profile` | `CompanyController#updateProfile` | S | — | — | — | — | — | — | — | — | — |
| 66 | GET | `/api/v1/company/users` | `CompanyController#getUsers` | S | — | — | — | — | — | — | — | — | — |
| 67 | GET | `/api/v1/compliance/dashboard` | `ComplianceController#getComplianceDashboard` | S | S | — | — | — | — | — | — | — | — |
| 68 | GET | `/api/v1/compliance/f29/alerts` | `F29AlertController#alerts` | S | S | — | — | — | — | — | — | — | — |
| 69 | GET | `/api/v1/crm/leads` | `CrmController#getLeads` | S | — | — | — | S | — | — | — | — | — |
| 70 | POST | `/api/v1/crm/leads` | `CrmController#createLead` | S | — | — | — | S | — | — | — | — | — |
| 71 | PUT | `/api/v1/crm/leads/{id}/status` | `CrmController#updateLeadStatus` | S | — | — | — | S | — | — | — | — | — |
| 72 | GET | `/api/v1/crm/quotes` | `CrmController#getQuotes` | S | — | — | — | S | — | — | — | — | — |
| 73 | POST | `/api/v1/crm/quotes` | `CrmController#createQuote` | S | — | — | — | S | — | — | — | — | — |
| 74 | POST | `/api/v1/crm/quotes/{id}/accept` | `CrmController#acceptQuote` | S | — | — | — | S | — | — | — | — | — |
| 75 | POST | `/api/v1/crm/quotes/{id}/reject` | `CrmController#rejectQuote` | S | — | — | — | S | — | — | — | — | — |
| 76 | GET | `/api/v1/dashboard/finance/metrics` | `FinanceDashboardController#getDashboardMetrics` | S | S | — | — | S | — | — | — | — | — |
| 77 | GET | `/api/v1/dashboard/recent-activity` | `RecentActivityController#getRecentActivity` | S | S | — | — | S | S | — | — | — | — |
| 78 | GET | `/api/v1/dms` | `DmsController#getDocuments` | S | S | — | — | — | — | — | — | — | — |
| 79 | POST | `/api/v1/dms` | `DmsController#uploadDocumentFile` | S | S | — | — | — | — | — | — | — | — |
| 80 | POST | `/api/v1/dms/ai-invoicing/process` | `AiInvoicingController#processInvoiceUpload` | S | S | — | — | — | — | — | — | — | — |
| 81 | POST | `/api/v1/dms/{id}/analyze` | `DmsController#analyzeDocument` | S | S | — | — | — | — | — | — | — | — |
| 82 | GET | `/api/v1/energy/alerts` | `EnergyController#getAlerts` | S | — | — | — | — | S | — | — | — | S |
| 83 | GET | `/api/v1/energy/charges` | `EnergyController#getCharges` | S | — | — | — | — | S | — | — | — | S |
| 84 | GET | `/api/v1/energy/metrics` | `EnergyController#getMetrics` | S | — | — | — | — | S | — | — | — | S |
| 85 | GET | `/api/v1/energy/stations` | `EnergyController#getStations` | S | — | — | — | — | S | — | — | — | S |
| 86 | GET | `/api/v1/fees` | `FeeQueryController#listFees` | S | S | — | — | — | — | — | — | — | — |
| 87 | POST | `/api/v1/fees/import` | `FeeImportController#importFees` | S | S | — | — | — | — | — | — | — | — |
| 88 | GET | `/api/v1/financial-shield/health` | `FinancialShieldController#getHealth` | S | S | S | — | — | — | — | — | — | — |
| 89 | GET | `/api/v1/fixed-assets` | `FixedAssetController#getAssets` | S | S | — | — | — | — | — | — | — | — |
| 90 | POST | `/api/v1/fixed-assets` | `FixedAssetController#registerAsset` | S | S | — | — | — | — | — | — | — | — |
| 91 | POST | `/api/v1/fixed-assets/run-depreciation` | `FixedAssetController#runDepreciation` | S | S | — | — | — | — | — | — | — | — |
| 92 | GET | `/api/v1/fixed-assets/{id}` | `FixedAssetController#getAsset` | S | S | — | — | — | — | — | — | — | — |
| 93 | GET | `/api/v1/fleet/metrics` | `FleetController#getMetrics` | S | — | — | — | — | S | — | — | — | — |
| 94 | GET | `/api/v1/integration/indicators/today` | `EconomicIndicatorsController#getIndicatorsToday` | A | A | A | A | A | A | A | A | A | A |
| 95 | GET | `/api/v1/inventory/products` | `InventoryController#getAllProducts` | S | — | — | — | — | S | — | — | — | — |
| 96 | POST | `/api/v1/inventory/products` | `InventoryController#createProduct` | S | — | — | — | — | S | — | — | — | — |
| 97 | DELETE | `/api/v1/inventory/products/{id}` | `InventoryController#deleteProduct` | S | — | — | — | — | S | — | — | — | — |
| 98 | GET | `/api/v1/inventory/products/{id}` | `InventoryController#getProduct` | S | — | — | — | — | S | — | — | — | — |
| 99 | PUT | `/api/v1/inventory/products/{id}` | `InventoryController#updateProduct` | S | — | — | — | — | S | — | — | — | — |
| 100 | GET | `/api/v1/inventory/products/{productId}/movements` | `InventoryController#getProductMovements` | S | — | — | — | — | S | — | — | — | — |
| 101 | POST | `/api/v1/inventory/products/{productId}/movements` | `InventoryController#registerMovement` | S | — | — | — | — | S | — | — | — | — |
| 102 | GET | `/api/v1/invoices` | `InvoiceController#getInvoices` | S | S | — | — | S | — | — | — | — | — |
| 103 | POST | `/api/v1/invoices` | `InvoiceController#createInvoice` | S | S | — | — | S | — | — | — | — | — |
| 104 | POST | `/api/v1/invoices/import` | `InvoiceImportController#importSiiCsv` | S | S | — | — | S | — | — | — | — | — |
| 105 | POST | `/api/v1/invoices/import/sii-csv` | `InvoiceImportController#importSiiCsv` | S | S | — | — | S | — | — | — | — | — |
| 106 | GET | `/api/v1/invoices/processing-errors` | `InvoiceProcessingErrorController#open` | S | S | — | — | — | — | S | — | — | — |
| 107 | POST | `/api/v1/invoices/processing-errors/{id}/resolve` | `InvoiceProcessingErrorController#resolve` | S | S | — | — | — | — | — | — | — | — |
| 108 | GET | `/api/v1/invoices/{id}` | `InvoiceController#getInvoice` | S | S | — | — | S | — | — | — | — | — |
| 109 | PUT | `/api/v1/invoices/{id}` | `InvoiceController#updateInvoice` | S | S | — | — | S | — | — | — | — | — |
| 110 | GET | `/api/v1/invoices/{id}/audit-trail` | `InvoiceController#getAuditTrail` | S | S | — | — | S | — | — | — | — | — |
| 111 | POST | `/api/v1/invoices/{id}/send` | `InvoiceController#sendInvoice` | S | S | — | — | S | — | — | — | — | — |
| 112 | GET | `/api/v1/learning/rules` | `LearningController#getRules` | S | S | — | — | — | — | — | — | — | — |
| 113 | POST | `/api/v1/learning/rules` | `LearningController#createRule` | S | S | — | — | — | — | — | — | — | — |
| 114 | DELETE | `/api/v1/learning/rules/{id}` | `LearningController#deleteRule` | S | S | — | — | — | — | — | — | — | — |
| 115 | GET | `/api/v1/learning/rules/{id}` | `LearningController#getRule` | S | S | — | — | — | — | — | — | — | — |
| 116 | PUT | `/api/v1/learning/rules/{id}` | `LearningController#updateRule` | S | S | — | — | — | — | — | — | — | — |
| 117 | GET | `/api/v1/mrp/bom` | `MrpController#getBoms` | S | — | — | — | — | S | — | — | — | — |
| 118 | POST | `/api/v1/mrp/bom` | `MrpController#createBom` | S | — | — | — | — | S | — | — | — | — |
| 119 | GET | `/api/v1/mrp/work-order` | `MrpController#getWorkOrders` | S | — | — | — | — | S | — | — | — | — |
| 120 | POST | `/api/v1/mrp/work-order` | `MrpController#createWorkOrder` | S | — | — | — | — | S | — | — | — | — |
| 121 | POST | `/api/v1/mrp/work-order/{id}/complete` | `MrpController#completeWorkOrder` | S | — | — | — | — | S | — | — | — | — |
| 122 | GET | `/api/v1/notifications/preferences` | `NotificationController#getPreferences` | A | A | A | A | A | A | A | A | A | A |
| 123 | PUT | `/api/v1/notifications/preferences` | `NotificationController#updatePreferences` | A | A | A | A | A | A | A | A | A | A |
| 124 | GET | `/api/v1/notifications/subscribe` | `NotificationController#subscribe` | A | A | A | A | A | A | A | A | A | A |
| 125 | PUT | `/api/v1/partners/{rut}/email` | `PartnerController#updateEmail` | S | S | — | — | S | — | — | — | — | — |
| 126 | POST | `/api/v1/payroll/calculate` | `PayrollController#calculatePayroll` | S | — | — | S | — | — | — | — | — | — |
| 127 | GET | `/api/v1/payroll/employee/me` | `EmployeeController#mine` | S | — | — | S | — | — | — | S | — | — |
| 128 | GET | `/api/v1/payroll/employee/payslips` | `PayrollController#getMyPayslips` | S | — | — | S | — | — | — | S | — | — |
| 129 | GET | `/api/v1/payroll/employees` | `PayrollController#getEmployees` | S | — | — | S | — | — | — | — | — | — |
| 130 | POST | `/api/v1/payroll/employees` | `EmployeeController#create` | S | — | — | S | — | — | — | — | — | — |
| 131 | GET | `/api/v1/payroll/employees/{id}` | `EmployeeController#get` | S | — | — | S | — | — | — | — | — | — |
| 132 | PUT | `/api/v1/payroll/employees/{id}` | `EmployeeController#update` | S | — | — | S | — | — | — | — | — | — |
| 133 | DELETE | `/api/v1/payroll/employees/{id}/user` | `EmployeeController#unlinkUser` | S | — | — | S | — | — | — | — | — | — |
| 134 | PUT | `/api/v1/payroll/employees/{id}/user` | `EmployeeController#linkUser` | S | — | — | S | — | — | — | — | — | — |
| 135 | POST | `/api/v1/payroll/lre/export` | `PayrollController#exportLreFile` | S | — | — | S | — | — | — | — | — | — |
| 136 | GET | `/api/v1/payroll/payslips` | `PayrollController#getPayslipsForPeriod` | S | — | — | S | — | — | — | — | — | — |
| 137 | POST | `/api/v1/payroll/periods` | `PayrollController#openPeriod` | S | — | — | S | — | — | — | — | — | — |
| 138 | POST | `/api/v1/payroll/previred/export` | `PayrollController#exportPreviredFile` | S | — | — | S | — | — | — | — | — | — |
| 139 | POST | `/api/v1/payroll/severance/calculate` | `PayrollController#calculateSeverance` | S | — | — | S | — | — | — | — | — | — |
| 140 | POST | `/api/v1/period-close/audit` | `PeriodCloseController#auditPeriod` | S | S | — | — | — | — | — | — | — | — |
| 141 | POST | `/api/v1/period-close/execute` | `PeriodCloseController#executeClose` | S | S | — | — | — | — | — | — | — | — |
| 142 | GET | `/api/v1/pos/products/search` | `PosController#searchProduct` | S | — | — | — | S | — | — | — | — | — |
| 143 | POST | `/api/v1/pos/sync` | `PosController#syncPendingTransactions` | S | — | — | — | S | — | — | — | — | — |
| 144 | GET | `/api/v1/pos/transactions` | `PosController#getTransactions` | S | — | — | — | S | — | — | — | — | — |
| 145 | POST | `/api/v1/pos/transactions` | `PosController#registerSale` | S | — | — | — | S | — | — | — | — | — |
| 146 | GET | `/api/v1/procurement/orders` | `PurchaseOrderController#getPurchaseOrders` | S | — | — | — | — | S | — | — | — | — |
| 147 | POST | `/api/v1/procurement/orders` | `PurchaseOrderController#createPurchaseOrder` | S | — | — | — | — | S | — | — | — | — |
| 148 | GET | `/api/v1/procurement/orders/{id}` | `PurchaseOrderController#getPurchaseOrder` | S | — | — | — | — | S | — | — | — | — |
| 149 | POST | `/api/v1/procurement/orders/{id}/received` | `PurchaseOrderController#markAsReceived` | S | — | — | — | — | S | — | — | — | — |
| 150 | POST | `/api/v1/procurement/orders/{id}/sent` | `PurchaseOrderController#markAsSent` | S | — | — | — | — | S | — | — | — | — |
| 151 | GET | `/api/v1/projects` | `ProjectController#getProjects` | S | — | — | — | — | S | — | — | — | — |
| 152 | POST | `/api/v1/projects` | `ProjectController#createProject` | S | — | — | — | — | S | — | — | — | — |
| 153 | GET | `/api/v1/projects/{id}` | `ProjectController#getProject` | S | — | — | — | — | S | — | — | — | — |
| 154 | PUT | `/api/v1/projects/{id}/status` | `ProjectController#updateStatus` | S | — | — | — | — | S | — | — | — | — |
| 155 | GET | `/api/v1/reporting/balance-sheet` | `ReportingController#getBalanceSheet` | S | S | — | — | — | — | S | — | — | — |
| 156 | POST | `/api/v1/reporting/f29/submit` | `ReportingController#submitF29` | S | S | — | — | — | — | S | — | — | — |
| 157 | GET | `/api/v1/reporting/income-statement` | `ReportingController#getIncomeStatement` | S | S | — | — | — | — | S | — | — | — |
| 158 | GET | `/api/v1/reporting/sales/excel` | `ReportingController#downloadSalesExcel` | S | S | — | — | — | — | S | — | — | — |
| 159 | POST | `/api/v1/reporting/weekly/generate` | `ReportingController#generateWeeklyReport` | S | S | — | — | — | — | S | — | — | — |
| 160 | GET | `/api/v1/reports/balance-sheet` | `ReportingController#getBalanceSheet` | S | S | — | — | — | — | S | — | — | — |
| 161 | POST | `/api/v1/reports/f29/submit` | `ReportingController#submitF29` | S | S | — | — | — | — | S | — | — | — |
| 162 | GET | `/api/v1/reports/income-statement` | `ReportingController#getIncomeStatement` | S | S | — | — | — | — | S | — | — | — |
| 163 | GET | `/api/v1/reports/sales/excel` | `ReportingController#downloadSalesExcel` | S | S | — | — | — | — | S | — | — | — |
| 164 | POST | `/api/v1/reports/weekly/generate` | `ReportingController#generateWeeklyReport` | S | S | — | — | — | — | S | — | — | — |
| 165 | GET | `/api/v1/sii/audit/report` | `TaxAuditController#getTaxComplianceAudit` | S | S | — | — | — | — | S | — | — | — |
| 166 | GET | `/api/v1/sii/caf` | `CafController#listCafs` | S | S | — | — | — | — | — | — | — | — |
| 167 | POST | `/api/v1/sii/caf` | `CafController#uploadCaf` | S | S | — | — | — | — | — | — | — | — |
| 168 | POST | `/api/v1/sii/dte/emit` | `DteEmissionController#emit` | S | S | — | — | S | — | — | — | — | — |
| 169 | POST | `/api/v1/sii/dte/{dteId}/send` | `SiiDteController#send` | S | S | — | — | — | — | — | — | — | — |
| 170 | GET | `/api/v1/sii/dte/{invoiceId}/pdf` | `DteEmissionController#pdf` | S | S | — | — | S | — | — | — | — | — |
| 171 | GET | `/api/v1/sii/dte/{invoiceId}/xml` | `DteEmissionController#xml` | S | S | — | — | S | — | — | — | — | — |
| 172 | GET | `/api/v1/sii/dte/{tipo}/{folio}` | `SiiDteController#status` | S | S | — | — | — | — | — | — | — | — |
| 173 | POST | `/api/v1/sii/ops/fetch-rcv` | `SiiIntegrationController#fetchRcv` | S | S | — | — | — | — | — | — | — | — |
| 174 | GET | `/api/v1/sii/status` | `SiiSyncController#status` | S | S | — | — | — | — | — | — | — | — |
| 175 | POST | `/api/v1/sii/sync` | `SiiSyncController#sync` | S | S | — | — | — | — | — | — | — | — |
| 176 | POST | `/api/v1/sso/users` | `SsoUserController#createUser` | S | — | — | — | — | — | — | — | — | — |
| 177 | GET | `/api/v1/sso/users/invitations` | `SsoUserController#pendingInvitations` | S | — | — | — | — | — | — | — | — | — |
| 178 | DELETE | `/api/v1/sso/users/invitations/{invitationId}` | `SsoUserController#revokeInvitation` | S | — | — | — | — | — | — | — | — | — |
| 179 | POST | `/api/v1/sso/users/invite` | `SsoUserController#inviteUser` | S | — | — | — | — | — | — | — | — | — |
| 180 | DELETE | `/api/v1/sso/users/{id}` | `SsoUserController#deactivateUser` | S | — | — | — | — | — | — | — | — | — |
| 181 | PUT | `/api/v1/sso/users/{id}/role` | `SsoUserController#updateRole` | S | — | — | — | — | — | — | — | — | — |
| 182 | GET | `/api/v1/sustainability/corfo-simulator` | `SustainabilityController#simulateCorfoBenefits` | S | — | — | — | — | S | S | — | — | — |
| 183 | GET | `/api/v1/sustainability/esg-report` | `SustainabilityController#getEsgReport` | S | — | — | — | — | S | S | — | — | — |
| 184 | GET | `/api/v1/sustainability/metrics/score` | `SustainabilityMetricsController#getGreenPassport` | S | — | — | — | — | S | S | — | — | — |
| 185 | GET | `/api/v1/sustainability/score` | `SustainabilityController#getGreenPassport` | S | — | — | — | — | S | S | — | — | — |
| 186 | GET | `/api/v1/treasury/ai-forecast` | `TreasuryController#getAiForecast` | S | S | S | — | — | — | — | — | — | — |
| 187 | GET | `/api/v1/treasury/cash-entries` | `TreasuryController#listCashEntries` | S | S | S | — | — | — | — | — | — | — |
| 188 | POST | `/api/v1/treasury/cash-entries` | `TreasuryController#recordCashEntryPlural` | S | S | S | — | — | — | — | — | — | — |
| 189 | POST | `/api/v1/treasury/cash-entry` | `TreasuryController#recordCashEntry` | S | S | S | — | — | — | — | — | — | — |
| 190 | GET | `/api/v1/treasury/cash-flow-daily` | `TreasuryController#getDailyCashFlow` | S | S | S | — | — | — | — | — | — | — |
| 191 | GET | `/api/v1/treasury/financial-ratios` | `TreasuryController#getFinancialRatios` | S | S | S | — | — | — | — | — | — | — |
| 192 | GET | `/api/v1/wms/locations` | `WmsController#getLocations` | S | — | — | — | — | S | — | — | — | — |
| 193 | POST | `/api/v1/wms/locations` | `WmsController#createLocation` | S | — | — | — | — | S | — | — | — | — |
| 194 | GET | `/api/v1/wms/picking` | `WmsController#getPickingTasks` | S | — | — | — | — | S | — | — | — | — |
| 195 | POST | `/api/v1/wms/picking` | `WmsController#createPickingTask` | S | — | — | — | — | S | — | — | — | — |
| 196 | POST | `/api/v1/wms/picking/{id}/complete` | `WmsController#completePickingTask` | S | — | — | — | — | S | — | — | — | — |

## Resumen

- Endpoints inventariados: **196** en 54 controllers (con energía apagada).
- Públicos: **5** (login, register, logout, y validar/aceptar invitación con token de un solo uso).
- Solo autenticados, sin rol específico: **7** (`/auth/me`, `/auth/companies`, `/auth/switch-company`,
  indicadores del día y notificaciones del propio usuario).

| Rol | Endpoints permitidos (incluye autenticados) |
|---|---:|
| ADMIN | 191 |
| ACCOUNTANT | 102 |
| TREASURER | 26 |
| HR | 21 |
| SALES | 38 |
| OPERATIONS | 43 |
| AUDITOR | 34 |
| USER | 9 |
| B2B_CLIENT | 10 |
| TECHNICIAN | 11 |

## Cambios D8 (2026-12-14)

- `GET /api/v1/company/onboarding/certificate` (ADMIN): datos públicos del certificado del firmante de la empresa de la sesión.

## Cambios respecto de la versión del 2026-11-21 (D10)

- 45 endpoints nuevos documentados (reclasificación 4299/5299 y liquidaciones por período de H3, asientos manuales y reverso, pagos de cuentas corrientes, nómina, invitaciones,
  multiempresa, emisión DTE, reporting, aprobación de acciones de IA, etc.).
- 100 filas retiradas: módulo `user`/`organizations`/`roles` (retirado en P6), `cleanup/november-rcv` (eliminado) y
  los controladores de energía que quedaron detrás del flag `energy-admin`.
- Un permiso cambió en el código: `GET /api/v1/company/profile` ahora lo leen ADMIN, ACCOUNTANT y SALES
  (antes solo ADMIN); `PUT` sigue siendo solo ADMIN.

## Auditoría de endpoints públicos

- El test anónimo (`unauthenticatedRequestsAreRejectedOutsideWhitelist`) recorre todos los endpoints: los no públicos responden 401/403 sin token.
- `SecurityConfig` deja públicos solo `OPTIONS`, `/api/v1/auth/**` (salvo `/auth/me`, `/auth/switch-company` y `/auth/companies`,
  que exigen sesión), `/actuator/health/**`, `/actuator/info` y `/error`. El resto de `/actuator/**` exige ADMIN.
- Login, registro e invitaciones tienen límite de intentos por IP (`RateLimitFilter` 10/min y `LoginRateLimiter` 5 en 15 min);
  desde D10 la IP no se puede falsificar con `X-Forwarded-For` (ver `ClientIpResolver`).
- Para decidir: `POST /api/v1/auth/companies` permite a cualquier usuario autenticado crear una empresa y quedar como su ADMIN
  (pensado para contadores que suman clientes).

## Cómo reproducir y actualizar

```bash
cd SII-ERP-AI-BACK
./gradlew test --tests "*PermissionMatrixTest"
```

El test falla si: (a) un endpoint no público no tiene `@PreAuthorize` ni la regla global, (b) un endpoint no público acepta anónimos,
(c) un rol permitido recibe 403, (d) un rol denegado recibe 2xx, o (e) esta tabla no coincide con el código.
En el caso (e), la tabla generada queda en `SII-ERP-AI-BACK/build/matriz-permisos-generada.md`: reemplazar las filas de arriba con ella.
