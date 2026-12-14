package com.casrusil.siierpai.modules.accounting.application.service;

import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.modules.treasury.domain.port.in.TreasuryAiPredictorUseCase;
import com.casrusil.siierpai.modules.treasury.domain.port.in.TreasuryAiPredictorUseCase.AiForecastReport;
import com.casrusil.siierpai.modules.treasury.domain.port.in.TreasuryAiPredictorUseCase.ForecastPoint;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

/**
 * Servicio para proyectar y reportar el flujo de caja.
 * Soporta proyección mensual y reporte diario detallado.
 */
@Service
public class CashFlowProjectionService {

    /** Días por mes de horizonte: 3 meses = 90 días, como el selector de /treasury. */
    public static final int DAYS_PER_MONTH = 30;
    private static final int MAX_MONTHS = 12;

    private final InvoiceRepository invoiceRepository;
    private final TreasuryAiPredictorUseCase treasuryForecast;

    public CashFlowProjectionService(InvoiceRepository invoiceRepository,
            TreasuryAiPredictorUseCase treasuryForecast) {
        this.invoiceRepository = invoiceRepository;
        this.treasuryForecast = treasuryForecast;
    }

    /**
     * MÉTODO NUEVO: Obtiene el flujo de caja diario REAL para un mes específico.
     */
    public DailyCashFlowReport getDailyCashFlow(CompanyId companyId, int year, int month) {
        YearMonth targetMonth = YearMonth.of(year, month);
        List<Invoice> allInvoices = invoiceRepository.findByCompanyId(companyId);

        // 1. Inicializar mapa con todos los días del mes en 0
        Map<Integer, DailySummary> dailyMap = new TreeMap<>();
        for (int day = 1; day <= targetMonth.lengthOfMonth(); day++) {
            dailyMap.put(day, new DailySummary(day, BigDecimal.ZERO, BigDecimal.ZERO));
        }

        // 2. Procesar Facturas Reales
        for (Invoice inv : allInvoices) {
            YearMonth invMonth = YearMonth.from(inv.getDate());
            if (invMonth.equals(targetMonth)) {
                int day = inv.getDate().getDayOfMonth();
                DailySummary summary = dailyMap.get(day);

                // Clasificar según tipo de transacción (Venta vs Compra)
                if (inv.getTransactionType() == TransactionType.SALE) {
                    summary.addIncome(inv.getTotalAmount());
                } else if (inv.getTransactionType() == TransactionType.PURCHASE) {
                    summary.addExpense(inv.getTotalAmount());
                }
            }
        }

        // 3. Convertir a lista de puntos de datos para el gráfico
        List<DailyDataPoint> dataPoints = new ArrayList<>();
        BigDecimal runningBalance = BigDecimal.ZERO; // Aquí podrías inyectar el saldo inicial del banco

        for (DailySummary summary : dailyMap.values()) {
            BigDecimal netDaily = summary.income.subtract(summary.expense);
            runningBalance = runningBalance.add(netDaily);

            dataPoints.add(new DailyDataPoint(
                    LocalDate.of(year, month, summary.day).toString(), // Formato String YYYY-MM-DD
                    summary.income,
                    summary.expense,
                    runningBalance));
        }

        // 4. Calcular totales
        BigDecimal totalIncome = dataPoints.stream().map(DailyDataPoint::income).reduce(BigDecimal.ZERO,
                BigDecimal::add);
        BigDecimal totalExpense = dataPoints.stream().map(DailyDataPoint::expense).reduce(BigDecimal.ZERO,
                BigDecimal::add);

        return new DailyCashFlowReport(dataPoints, totalIncome, totalExpense);
    }

    /**
     * Proyección mensual de caja para el asistente de IA (H6).
     *
     * <p>Antes devolvía siempre una proyección vacía (sin meses y promedios en 0), así que el
     * contexto de la IA decía "liquidez saludable" sin datos. Ahora agrupa por mes la misma
     * proyección diaria de {@code /treasury} ({@link TreasuryAiPredictorUseCase}): saldo real de
     * Caja y Banco más los documentos abiertos <b>con asiento</b> en su vencimiento (regla B34;
     * los sin contabilizar se informan aparte y no se suman). No repite ningún cálculo.</p>
     *
     * <p>Si la tesorería no tiene datos ({@code dataAvailable = false}) la proyección vuelve
     * sin meses ni montos y con {@code dataAvailable = false}: quien la use debe decir
     * "sin datos suficientes" y no mostrar $0.</p>
     *
     * @param monthsAhead meses de horizonte (1 a 12); cada mes son {@value #DAYS_PER_MONTH} días
     */
    public CashFlowProjection projectCashFlow(CompanyId companyId, int monthsAhead) {
        int months = Math.max(1, Math.min(monthsAhead, MAX_MONTHS));
        int days = months * DAYS_PER_MONTH;
        AiForecastReport forecast = treasuryForecast.predictCashFlow(companyId, days);

        if (!forecast.dataAvailable()) {
            return new CashFlowProjection(List.of(), null, null, false, forecast.message(), days, null, null,
                    null, null, nz(forecast.unpostedReceivables()), nz(forecast.unpostedPayables()),
                    forecast.unpostedDocuments(), forecast.riskAlerts(), null, null);
        }

        // Meses calendario del horizonte (el primero y el último pueden ser parciales).
        Map<YearMonth, BigDecimal[]> byMonth = new LinkedHashMap<>();
        Map<YearMonth, BigDecimal> closingBalance = new LinkedHashMap<>();
        BigDecimal minimum = forecast.currentLiquidity();
        LocalDate firstNegative = null;
        for (ForecastPoint point : forecast.dailyForecast()) {
            LocalDate day = LocalDate.parse(point.date());
            YearMonth month = YearMonth.from(day);
            if (point.estimatedAmount().compareTo(minimum) < 0) {
                minimum = point.estimatedAmount();
            }
            if (firstNegative == null && point.estimatedAmount().signum() < 0) {
                firstNegative = day;
            }
            BigDecimal[] flows = byMonth.computeIfAbsent(month, m -> new BigDecimal[] { BigDecimal.ZERO,
                    BigDecimal.ZERO });
            flows[0] = flows[0].add(nz(point.inflows()));
            flows[1] = flows[1].add(nz(point.outflows()));
            closingBalance.put(month, point.estimatedAmount());
        }
        List<MonthlyProjection> monthly = new ArrayList<>();
        for (Map.Entry<YearMonth, BigDecimal[]> e : byMonth.entrySet()) {
            BigDecimal in = e.getValue()[0];
            BigDecimal out = e.getValue()[1];
            monthly.add(new MonthlyProjection(e.getKey(), in, out, in.subtract(out), closingBalance.get(e.getKey())));
        }

        BigDecimal divisor = BigDecimal.valueOf(months);
        BigDecimal avgIn = nz(forecast.expectedInflows()).divide(divisor, 0, RoundingMode.HALF_UP);
        BigDecimal avgOut = nz(forecast.expectedOutflows()).divide(divisor, 0, RoundingMode.HALF_UP);
        return new CashFlowProjection(monthly, avgIn, avgOut, true, forecast.message(), days,
                forecast.currentLiquidity(), forecast.predictedLiquidity(),
                nz(forecast.overdueReceivables()), nz(forecast.overduePayables()),
                nz(forecast.unpostedReceivables()), nz(forecast.unpostedPayables()),
                forecast.unpostedDocuments(), forecast.riskAlerts(), minimum, firstNegative);
    }

    private static BigDecimal nz(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }

    // --- Clases Internas y DTOs ---

    private static class DailySummary {
        int day;
        BigDecimal income;
        BigDecimal expense;

        DailySummary(int day, BigDecimal income, BigDecimal expense) {
            this.day = day;
            this.income = income;
            this.expense = expense;
        }

        void addIncome(BigDecimal amount) {
            this.income = this.income.add(amount);
        }

        void addExpense(BigDecimal amount) {
            this.expense = this.expense.add(amount);
        }
    }

    public record DailyDataPoint(String date, BigDecimal income, BigDecimal expense, BigDecimal balance) {
    }

    public record DailyCashFlowReport(List<DailyDataPoint> days, BigDecimal totalIncome, BigDecimal totalExpense) {
    }

    /**
     * Proyección mensual derivada de la de tesorería.
     *
     * @param monthlyProjections  meses calendario del horizonte (vacío si no hay datos)
     * @param avgMonthlyInflow    cobros esperados del horizonte / meses ({@code null} sin datos)
     * @param avgMonthlyOutflow   pagos esperados del horizonte / meses ({@code null} sin datos)
     * @param dataAvailable       {@code false}: no hay movimientos de caja o banco ni documentos
     *                            contabilizados abiertos; no hay montos que mostrar
     * @param message             explicación de la tesorería
     * @param horizonDays         días proyectados
     * @param currentBalance      saldo actual de Caja y Banco ({@code null} sin datos)
     * @param projectedBalance    saldo al final del horizonte, igual al "proyectado" de /treasury
     * @param overdueReceivables  cobros ya vencidos (incluidos en la proyección)
     * @param overduePayables     pagos ya vencidos (incluidos en la proyección)
     * @param unpostedReceivables ventas abiertas sin asiento (B34: no se suman)
     * @param unpostedPayables    compras abiertas sin asiento (B34: no se suman)
     * @param unpostedDocuments   cantidad de documentos sin asiento
     * @param alerts              alertas de la tesorería
     * @param minimumBalance      saldo diario más bajo del horizonte ({@code null} sin datos)
     * @param firstNegativeDate   primer día con saldo negativo ({@code null} si no hay)
     */
    public record CashFlowProjection(List<MonthlyProjection> monthlyProjections, BigDecimal avgMonthlyInflow,
            BigDecimal avgMonthlyOutflow, boolean dataAvailable, String message, int horizonDays,
            BigDecimal currentBalance, BigDecimal projectedBalance, BigDecimal overdueReceivables,
            BigDecimal overduePayables, BigDecimal unpostedReceivables, BigDecimal unpostedPayables,
            int unpostedDocuments, List<String> alerts, BigDecimal minimumBalance, LocalDate firstNegativeDate) {
        /** Algún día del horizonte (no solo el cierre de mes) queda con saldo negativo. */
        public boolean hasNegativeMonths() {
            return firstNegativeDate != null;
        }

        public YearMonth firstNegativeMonth() {
            return firstNegativeDate == null ? null : YearMonth.from(firstNegativeDate);
        }
    }

    public record MonthlyProjection(YearMonth month, BigDecimal projectedInflow, BigDecimal projectedOutflow,
            BigDecimal netCashFlow, BigDecimal runningBalance) {
    }
}
