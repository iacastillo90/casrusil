package com.casrusil.siierpai.modules.ai_assistant.domain.service;

import com.casrusil.siierpai.modules.accounting.application.service.CashFlowProjectionService;
import com.casrusil.siierpai.modules.accounting.application.service.DuplicateInvoiceDetector;
import com.casrusil.siierpai.modules.accounting.application.service.SuspiciousAmountDetector;
import com.casrusil.siierpai.modules.accounting.domain.model.AuditAlert;
import com.casrusil.siierpai.modules.accounting.domain.model.DraftF29;
import com.casrusil.siierpai.modules.accounting.domain.service.F29CalculatorService;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.SearchInvoicesUseCase;
import com.casrusil.siierpai.modules.sustainability.infrastructure.persistence.repository.SustainabilityRecordRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.util.ClpFormat;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Servicio que construye el contexto financiero real para el Financial Advisor.
 * Extrae datos de múltiples fuentes (F29, Facturas, Auditoría, Cash Flow) y
 * los formatea para consumo de la IA.
 */
@Service
public class FinancialContextBuilder {

        private final F29CalculatorService f29CalculatorService;
        private final SearchInvoicesUseCase searchInvoicesUseCase;
        private final CashFlowProjectionService cashFlowProjectionService;
        private final DuplicateInvoiceDetector duplicateDetector;
        private final SuspiciousAmountDetector suspiciousAmountDetector;
        private final SustainabilityRecordRepository sustainabilityRepository;

        public FinancialContextBuilder(F29CalculatorService f29CalculatorService,
                        SearchInvoicesUseCase searchInvoicesUseCase,
                        CashFlowProjectionService cashFlowProjectionService,
                        DuplicateInvoiceDetector duplicateDetector,
                        SuspiciousAmountDetector suspiciousAmountDetector,
                        SustainabilityRecordRepository sustainabilityRepository) {
                this.f29CalculatorService = f29CalculatorService;
                this.searchInvoicesUseCase = searchInvoicesUseCase;
                this.cashFlowProjectionService = cashFlowProjectionService;
                this.duplicateDetector = duplicateDetector;
                this.suspiciousAmountDetector = suspiciousAmountDetector;
                this.sustainabilityRepository = sustainabilityRepository;
        }

        /**
         * Construye el contexto financiero completo con datos reales.
         */
        public String buildDailyContext(CompanyId companyId) {
                YearMonth currentMonth = YearMonth.now();
                LocalDate today = LocalDate.now();

                // 1. Situación Fiscal (F29) - DATOS REALES
                DraftF29 f29Draft = f29CalculatorService.calculateDraftF29(companyId, currentMonth);
                var f29 = f29Draft.report();

                // 2. Análisis de Facturas
                List<Invoice> allInvoices = searchInvoicesUseCase.getInvoicesByCompany(companyId);

                List<Invoice> currentMonthInvoices = allInvoices.stream()
                                .filter(inv -> inv.getTransactionType() == com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType.SALE)
                                .filter(inv -> YearMonth.from(inv.getDate()).equals(currentMonth))
                                .toList();

                // Facturas de VENTA impagas y vencidas (vencimiento real o, si no hay, 30 días).
                // Antes sumaba también compras y facturas pagadas como "riesgo de no pago".
                List<Invoice> overdueInvoices = allInvoices.stream()
                                .filter(inv -> inv.getTransactionType() == com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType.SALE)
                                .filter(inv -> inv.getStatus() != com.casrusil.siierpai.modules.invoicing.domain.model.PaymentStatus.PAID
                                                && inv.getStatus() != com.casrusil.siierpai.modules.invoicing.domain.model.PaymentStatus.CANCELLED)
                                .filter(inv -> (inv.getDueDate() != null ? inv.getDueDate() : inv.getDate().plusDays(30))
                                                .isBefore(today))
                                .toList();

                BigDecimal totalOverdue = overdueInvoices.stream()
                                .map(Invoice::getTotalAmount)
                                .reduce(BigDecimal.ZERO, BigDecimal::add);

                // 3. Proyección de Flujo de Caja (3 meses): la de /treasury agrupada por mes.
                CashFlowProjectionService.CashFlowProjection cashFlowProjection = cashFlowProjectionService
                                .projectCashFlow(companyId, 3);

                // 4. Alertas de Auditoría
                List<AuditAlert> duplicates = duplicateDetector.detectDuplicates(companyId);
                List<AuditAlert> suspicious = suspiciousAmountDetector.detectSuspiciousAmounts(companyId);

                long criticalAlerts = duplicates.stream()
                                .filter(a -> a.getSeverity() == AuditAlert.Severity.CRITICAL)
                                .count()
                                + suspicious.stream()
                                                .filter(a -> a.getSeverity() == AuditAlert.Severity.CRITICAL)
                                                .count();

                // 5. Construir el contexto formateado
                StringBuilder context = new StringBuilder();

                context.append(String.format("""
                                📅 DATOS FINANCIEROS REALES AL %s:

                                💰 SITUACIÓN FISCAL (F29 EN TIEMPO REAL):
                                   - Período: %s
                                   - Ventas Netas: $%s
                                   - Compras Netas: $%s
                                   - IVA Débito (Ventas): $%s
                                   - IVA Crédito (Compras): $%s
                                   - 💸 IMPUESTO A PAGAR ESTIMADO: $%s
                                """,
                                today.format(DateTimeFormatter.ISO_DATE),
                                currentMonth,
                                formatMoney(f29.totalSalesTaxable()),
                                formatMoney(f29.totalPurchasesTaxable()),
                                formatMoney(f29.vatDebit()),
                                formatMoney(f29.vatCredit()),
                                formatMoney(f29.vatPayable())));

                context.append(String.format("""

                                📊 FLUJO DE CAJA Y FACTURACIÓN:
                                   - Facturas emitidas este mes: %d
                                   - Facturas de venta vencidas: %d
                                   - Monto total en riesgo de no pago: $%s
                                """,
                                currentMonthInvoices.size(),
                                overdueInvoices.size(),
                                formatMoney(totalOverdue)));

                // Proyección de caja: la misma de /treasury (H6), o "sin datos suficientes".
                context.append(cashFlowSection(cashFlowProjection));

                // Alertas de auditoría
                if (criticalAlerts > 0 || !duplicates.isEmpty() || !suspicious.isEmpty()) {
                        context.append(String.format("""

                                        🚨 ALERTAS DE AUDITORÍA:
                                           - Alertas críticas: %d
                                           - Facturas duplicadas detectadas: %d
                                           - Montos sospechosos detectados: %d
                                        """,
                                        criticalAlerts,
                                        duplicates.size(),
                                        suspicious.size()));
                }

                // Warnings del F29
                if (!f29Draft.warnings().isEmpty()) {
                        context.append("\n⚠️ ADVERTENCIAS FISCALES:\n");
                        for (var warning : f29Draft.warnings()) {
                                context.append("   - ").append(warning.message()).append("\n");
                        }
                }

                // 6. Métricas de Sostenibilidad (Nuevo)
                LocalDateTime startMonth = currentMonth.atDay(1).atStartOfDay();
                LocalDateTime endMonth = currentMonth.atEndOfMonth().atTime(23, 59, 59);
                BigDecimal monthlyCarbon = sustainabilityRepository.sumCarbonFootprintBetween(companyId.getValue(),
                                startMonth, endMonth);
                if (monthlyCarbon == null) {
                        // Sin registros no hay huella que informar: no se presenta 0 como "bajo impacto".
                        context.append("""

                                        🌱 IMPACTO AMBIENTAL (MES ACTUAL):
                                           - Sin datos suficientes: no hay registros de huella de carbono este mes.
                                        """);
                } else {
                        context.append(String.format("""

                                        🌱 IMPACTO AMBIENTAL ESTIMADO (MES ACTUAL):
                                           - Huella de Carbono: %s kgCO2e
                                           - Estado: %s
                                        """,
                                        formatMoney(monthlyCarbon),
                                        monthlyCarbon.doubleValue() < 1000 ? "🟢 Bajo Impacto" : "🟡 Impacto Moderado"));
                }

                return context.toString();
        }

        /**
         * Sección de liquidez del contexto. Sale de {@link CashFlowProjectionService#projectCashFlow},
         * que agrupa la proyección de /treasury (solo documentos con asiento, regla B34). Sin datos
         * no escribe montos: dice "sin datos suficientes" para que la IA no invente cifras.
         */
        static String cashFlowSection(CashFlowProjectionService.CashFlowProjection projection) {
                StringBuilder out = new StringBuilder();
                if (projection == null || !projection.dataAvailable()) {
                        out.append("""

                                        💧 PROYECCIÓN DE CAJA:
                                           - Sin datos suficientes para proyectar la caja: no hay movimientos de Caja o Banco \
                                        ni documentos abiertos contabilizados. No hay saldo ni proyección que informar; \
                                        no estimes montos de liquidez.
                                        """);
                        if (projection != null && projection.unpostedDocuments() > 0) {
                                out.append(unpostedLine(projection));
                        }
                        return out.toString();
                }

                int months = Math.max(1, projection.horizonDays() / CashFlowProjectionService.DAYS_PER_MONTH);
                if (projection.hasNegativeMonths()) {
                        out.append(String.format("""

                                        ⚠️ ALERTA DE LIQUIDEZ (misma proyección de Tesorería, %d días):
                                           - El saldo de Caja y Banco queda negativo el %s (mínimo %s)
                                        """,
                                        projection.horizonDays(),
                                        projection.firstNegativeDate().format(DateTimeFormatter.ISO_DATE),
                                        ClpFormat.format(projection.minimumBalance())));
                } else {
                        out.append(String.format("""

                                        ✅ LIQUIDEZ (misma proyección de Tesorería, %d días):
                                           - Sin saldo negativo en el horizonte
                                        """,
                                        projection.horizonDays()));
                }
                out.append(String.format("""
                                   - Saldo actual de Caja y Banco: %s
                                   - Saldo proyectado al final del horizonte: %s
                                   - Promedio mensual (%d meses): Cobros %s | Pagos %s
                                """,
                                ClpFormat.format(projection.currentBalance()),
                                ClpFormat.format(projection.projectedBalance()),
                                months,
                                ClpFormat.format(projection.avgMonthlyInflow()),
                                ClpFormat.format(projection.avgMonthlyOutflow())));
                for (CashFlowProjectionService.MonthlyProjection month : projection.monthlyProjections()) {
                        out.append(String.format("   - %s: cobros %s, pagos %s, saldo al cierre %s%n",
                                        month.month(),
                                        ClpFormat.format(month.projectedInflow()),
                                        ClpFormat.format(month.projectedOutflow()),
                                        ClpFormat.format(month.runningBalance())));
                }
                if (projection.overdueReceivables() != null && projection.overdueReceivables().signum() > 0) {
                        out.append("   - Cobros vencidos (proyectados para mañana): ")
                                        .append(ClpFormat.format(projection.overdueReceivables())).append("\n");
                }
                if (projection.overduePayables() != null && projection.overduePayables().signum() > 0) {
                        out.append("   - Pagos vencidos (proyectados para mañana): ")
                                        .append(ClpFormat.format(projection.overduePayables())).append("\n");
                }
                if (projection.unpostedDocuments() > 0) {
                        out.append(unpostedLine(projection));
                }
                return out.toString();
        }

        private static String unpostedLine(CashFlowProjectionService.CashFlowProjection projection) {
                return "   - Sin contabilizar (NO incluidos en la proyección): " + projection.unpostedDocuments()
                                + (projection.unpostedDocuments() == 1 ? " documento" : " documentos")
                                + ", por cobrar " + ClpFormat.format(projection.unpostedReceivables())
                                + ", por pagar " + ClpFormat.format(projection.unpostedPayables()) + "\n";
        }

        private String formatMoney(BigDecimal amount) {
                if (amount == null) {
                        return "0";
                }
                return String.format("%,.0f", amount);
        }
}
