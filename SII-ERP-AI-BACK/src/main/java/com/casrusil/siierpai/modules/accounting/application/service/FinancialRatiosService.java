package com.casrusil.siierpai.modules.accounting.application.service;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class FinancialRatiosService {

    private final AccountingEntryRepository accountingEntryRepository;

    /** Grupos del plan de cuentas sembrado (ChileanChartOfAccountsSeeder). */
    static final String CURRENT_ASSETS = "11";
    static final String INVENTORY = "1103";
    static final String CURRENT_LIABILITIES = "21";
    static final String EXPENSES = "5";
    private static final int RUNWAY_WINDOW_DAYS = 90;
    private static final int MAX_RUNWAY_DAYS = 999;

    public FinancialRatiosService(AccountingEntryRepository accountingEntryRepository) {
        this.accountingEntryRepository = accountingEntryRepository;
    }

    public LiquidityReport getLiquidityRatios(CompanyId companyId, int year, int month) {
        YearMonth currentPeriod = YearMonth.of(year, month);
        YearMonth previousPeriod = currentPeriod.minusMonths(1);

        // Calcular ratios para el mes actual y el anterior (para ver la variación)
        Ratios current = calculateRatiosForDate(companyId, currentPeriod.atEndOfMonth());
        Ratios previous = calculateRatiosForDate(companyId, previousPeriod.atEndOfMonth());

        return new LiquidityReport(
                current.currentRatio,
                calculateDelta(current.currentRatio, previous.currentRatio),
                current.acidTest,
                calculateDelta(current.acidTest, previous.acidTest),
                current.workingCapital,
                getDaysRunway(current.workingCapital, averageDailyExpenses(companyId, currentPeriod.atEndOfMonth())));
    }

    /**
     * Salud financiera de 0 a 100 según la liquidez a la fecha: 60% razón corriente
     * (2,0 o más = 100) y 40% prueba ácida (1,0 o más = 100). Vacío si la empresa todavía
     * no tiene activos ni pasivos circulantes contabilizados.
     */
    public java.util.Optional<BigDecimal> financialHealthScore(CompanyId companyId, LocalDate asOfDate) {
        Ratios ratios = calculateRatiosForDate(companyId, asOfDate);
        if (!ratios.hasData) {
            return java.util.Optional.empty();
        }
        BigDecimal currentScore = scale(ratios.currentRatio, new BigDecimal("2"));
        BigDecimal acidScore = scale(ratios.acidTest, BigDecimal.ONE);
        return java.util.Optional.of(currentScore.multiply(new BigDecimal("0.6"))
                .add(acidScore.multiply(new BigDecimal("0.4")))
                .setScale(2, RoundingMode.HALF_UP));
    }

    /** Lleva un ratio a 0..100, donde {@code target} o más vale 100. */
    private static BigDecimal scale(BigDecimal ratio, BigDecimal target) {
        if (ratio.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal score = ratio.multiply(new BigDecimal("100")).divide(target, 2, RoundingMode.HALF_UP);
        return score.min(new BigDecimal("100"));
    }

    private Ratios calculateRatiosForDate(CompanyId companyId, LocalDate asOfDate) {
        List<AccountingEntry> entries = accountingEntryRepository.findByCompanyId(companyId);

        Map<String, BigDecimal> balances = new HashMap<>();

        // 1. Calcular saldos acumulados a la fecha de corte (Incluyendo TODO el día de
        // corte)
        for (AccountingEntry entry : entries) {
            // CORRECCION: Usar getEntryDate() y comparison !isAfter para incluir el día
            // completo
            if (!entry.getEntryDate().isAfter(asOfDate)) {
                for (AccountingEntryLine line : entry.getLines()) {
                    // Saldo Deudor Base (Debe - Haber)
                    balances.merge(line.accountCode(), line.debit().subtract(line.credit()), BigDecimal::add);
                }
            }
        }

        // 2. Clasificar según Plan de Cuentas
        // Activo Circulante: grupo 11 del plan de cuentas sembrado (1101 Caja, 1103 Existencias...).
        // Antes se buscaba "1.1", un formato que el plan no usa, y el resultado era siempre 0.
        BigDecimal currentAssets = sumByPrefix(balances, CURRENT_ASSETS);

        // Existencias: grupo 1103 del plan de cuentas
        BigDecimal inventory = sumByPrefix(balances, INVENTORY);

        // Pasivo Circulante: grupo 21 (saldo acreedor, se pasa a positivo)
        BigDecimal currentLiabilities = sumByPrefix(balances, CURRENT_LIABILITIES).abs();

        // 3. Protección contra División por Cero y Cálculo de Capital de Trabajo seguro
        if (currentLiabilities.compareTo(BigDecimal.ZERO) == 0) {
            // Si no hay pasivos:
            // - Capital de Trabajo = Activo Circulante - 0 = Activo Circulante (CORRECTO)
            // - Ratios de liquidez: Técnicamente infinitos, usamos valores altos
            // indicativos (999.00) si hay activos.
            BigDecimal safeAssets = currentAssets.compareTo(BigDecimal.ZERO) > 0 ? currentAssets : BigDecimal.ZERO;
            BigDecimal infiniteRatio = safeAssets.compareTo(BigDecimal.ZERO) > 0 ? new BigDecimal("999.00")
                    : BigDecimal.ZERO;

            return new Ratios(infiniteRatio, infiniteRatio, safeAssets, safeAssets.signum() > 0);
        }

        // 4. Cálculos Financieros
        // Razón Corriente = Activo Circulante / Pasivo Circulante
        BigDecimal currentRatio = currentAssets.divide(currentLiabilities, 2, RoundingMode.HALF_UP);

        // Prueba Ácida = (Activo Circulante - Inventario) / Pasivo Circulante
        BigDecimal quickAssets = currentAssets.subtract(inventory);
        BigDecimal acidTest = quickAssets.divide(currentLiabilities, 2, RoundingMode.HALF_UP);

        // Capital de Trabajo = Activo Circulante - Pasivo Circulante
        BigDecimal workingCapital = currentAssets.subtract(currentLiabilities);

        return new Ratios(currentRatio, acidTest, workingCapital, true);
    }

    private BigDecimal sumByPrefix(Map<String, BigDecimal> balances, String prefix) {
        return balances.entrySet().stream()
                .filter(e -> e.getKey().startsWith(prefix))
                .map(Map.Entry::getValue)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private String calculateDelta(BigDecimal current, BigDecimal previous) {
        // Evitar null pointer si es el primer mes
        if (previous == null)
            return "+0.0";
        BigDecimal delta = current.subtract(previous);
        String sign = delta.compareTo(BigDecimal.ZERO) >= 0 ? "+" : "";
        return sign + delta.toPlainString();
    }

    /**
     * Días que alcanza el capital de trabajo al ritmo de gasto real: capital de trabajo dividido
     * por el gasto diario promedio de los últimos 90 días (cuentas de resultado del grupo 5).
     * Antes se usaba un gasto fijo de $300.000 diarios para todas las empresas.
     */
    private int getDaysRunway(BigDecimal workingCapital, BigDecimal dailyBurnRate) {
        if (workingCapital.compareTo(BigDecimal.ZERO) <= 0)
            return 0;
        if (dailyBurnRate.signum() <= 0)
            return MAX_RUNWAY_DAYS;
        return Math.min(MAX_RUNWAY_DAYS,
                workingCapital.divide(dailyBurnRate, 0, RoundingMode.HALF_UP).intValue());
    }

    private BigDecimal averageDailyExpenses(CompanyId companyId, LocalDate asOfDate) {
        LocalDate from = asOfDate.minusDays(RUNWAY_WINDOW_DAYS - 1L);
        BigDecimal expenses = BigDecimal.ZERO;
        for (AccountingEntry entry : accountingEntryRepository.findByCompanyId(companyId)) {
            LocalDate date = entry.getEntryDate();
            if (date.isBefore(from) || date.isAfter(asOfDate)) {
                continue;
            }
            for (AccountingEntryLine line : entry.getLines()) {
                if (line.accountCode().startsWith(EXPENSES)) {
                    expenses = expenses.add(line.debit().subtract(line.credit()));
                }
            }
        }
        return expenses.signum() <= 0 ? BigDecimal.ZERO
                : expenses.divide(BigDecimal.valueOf(RUNWAY_WINDOW_DAYS), 2, RoundingMode.HALF_UP);
    }

    private record Ratios(BigDecimal currentRatio, BigDecimal acidTest, BigDecimal workingCapital,
            boolean hasData) {
    }

    public record LiquidityReport(
            BigDecimal currentRatio,
            String currentRatioDelta,
            BigDecimal acidTest,
            String acidTestDelta,
            BigDecimal workingCapital,
            int daysRunway) {
    }
}
