package com.casrusil.siierpai.modules.accounting.application.service;

import com.casrusil.siierpai.modules.accounting.domain.dto.IncomeStatementReportDTO;
import com.casrusil.siierpai.modules.accounting.domain.model.Account;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountConstants;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountType;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Servicio de aplicación para generar reportes financieros inteligentes.
 */
@Service
public class ReportingService {

    private final AccountingEntryRepository entryRepo;
    private final AccountRepository accountRepo;
    private final AiFinancialAnalyst aiAnalyst;

    public ReportingService(AccountingEntryRepository entryRepo, AccountRepository accountRepo,
            AiFinancialAnalyst aiAnalyst) {
        this.entryRepo = entryRepo;
        this.accountRepo = accountRepo;
        this.aiAnalyst = aiAnalyst;
    }

    public IncomeStatementReportDTO generateIncomeStatement(LocalDate from, LocalDate to) {
        CompanyId companyId = CompanyContext.requireCompanyId();

        // 1. Asientos del período, sin los de cierre: el cierre mensual salda las
        // cuentas de resultado contra patrimonio y dejaría el estado en cero.
        List<AccountingEntry> entries = entryRepo.findByCompanyIdAndEntryDateBetween(companyId, from, to).stream()
                .filter(e -> !e.getEntryDate().isBefore(from) && !e.getEntryDate().isAfter(to))
                .filter(e -> e.getType() != EntryType.CLOSING)
                .toList();

        // 2. Mapa de cuentas para clasificar por tipo cuando el código no basta.
        Map<String, Account> accountMap = accountRepo.findAll(companyId).stream()
                .collect(Collectors.toMap(Account::getCode, Function.identity(), (a, b) -> a));

        // 3. Clasificación por línea:
        //    41xx (y el legado 3.1.01) → ingresos operacionales
        //    4299 Ingresos por clasificar → aparte, hasta que se reclasifique
        //    otras 4xxx (42 "Otros ingresos", p. ej. un aporte de caja) → no operacionales
        //    51xx → costo de ventas; resto de 5xxx/6xxx → gastos de operación
        BigDecimal revenue = BigDecimal.ZERO;
        BigDecimal nonOperatingIncome = BigDecimal.ZERO;
        BigDecimal unclassifiedIncome = BigDecimal.ZERO;
        BigDecimal costs = BigDecimal.ZERO;
        BigDecimal expenses = BigDecimal.ZERO;
        BigDecimal inventoryDebits = BigDecimal.ZERO;
        List<AccountingEntry> resultEntries = new ArrayList<>();

        for (AccountingEntry entry : entries) {
            boolean touchesResults = false;
            for (AccountingEntryLine line : entry.getLines()) {
                String code = line.accountCode();
                Account account = accountMap.get(code);
                BigDecimal debit = nz(line.debit());
                BigDecimal credit = nz(line.credit());
                Category category = classify(code, account);
                switch (category) {
                    case OPERATING_REVENUE -> revenue = revenue.add(credit.subtract(debit));
                    case NON_OPERATING_INCOME -> nonOperatingIncome = nonOperatingIncome.add(credit.subtract(debit));
                    case UNCLASSIFIED_INCOME -> unclassifiedIncome = unclassifiedIncome.add(credit.subtract(debit));
                    case COST_OF_SALES -> costs = costs.add(debit.subtract(credit));
                    case OPERATING_EXPENSE -> expenses = expenses.add(debit.subtract(credit));
                    case INVENTORY -> inventoryDebits = inventoryDebits.add(debit);
                    case OTHER -> { }
                }
                if (category != Category.INVENTORY && category != Category.OTHER) {
                    touchesResults = true;
                }
            }
            if (touchesResults) {
                resultEntries.add(entry);
            }
        }

        BigDecimal grossProfit = revenue.subtract(costs);
        BigDecimal operatingIncome = grossProfit.subtract(expenses);
        BigDecimal netIncome = operatingIncome.add(nonOperatingIncome).add(unclassifiedIncome);

        // 4. Advertencias: el estado no inventa un costo de ventas, pero dice cuándo falta.
        List<String> warnings = new ArrayList<>();
        if (revenue.signum() > 0 && costs.signum() == 0 && inventoryDebits.signum() > 0) {
            warnings.add("No hay costo de ventas registrado en el período, pero entraron "
                    + formatMoney(inventoryDebits) + " a existencias (compras). Mientras no se registre la salida "
                    + "de mercaderías (asiento de costo de ventas) o se reclasifiquen las existencias por "
                    + "clasificar, la utilidad bruta y los márgenes quedan sobrestimados.");
        }
        if (unclassifiedIncome.signum() != 0) {
            warnings.add("Hay " + formatMoney(unclassifiedIncome) + " en Ingresos por clasificar (4299): no se "
                    + "cuentan como ingresos operacionales. Reclasifícalos con un asiento manual según su "
                    + "naturaleza (venta, otro ingreso, aporte, traspaso).");
        }
        if (nonOperatingIncome.signum() != 0) {
            warnings.add("Se informan " + formatMoney(nonOperatingIncome) + " de ingresos no operacionales "
                    + "(cuentas 42, p. ej. aportes de caja) fuera de los ingresos operacionales.");
        }

        // 5. Resumen de IA (valor agregado: si falla, el estado sale igual y sin el error crudo).
        String financialContext = String.format(
                "Ingresos operacionales: %s, Costo de ventas: %s, Gastos: %s, Ingresos no operacionales: %s, "
                        + "Utilidad: %s. Periodo: %s - %s",
                formatMoney(revenue), formatMoney(costs), formatMoney(expenses), formatMoney(nonOperatingIncome),
                formatMoney(netIncome), from, to);
        String analysis;
        try {
            analysis = aiAnalyst.generateExecutiveSummary(financialContext);
        } catch (Exception ex) {
            analysis = "Resumen de IA no disponible temporalmente.";
        }

        return new IncomeStatementReportDTO(
                new IncomeStatementReportDTO.PeriodDTO(from, to),
                revenue, costs, grossProfit, expenses, netIncome,
                calculateMargin(netIncome, revenue),
                buildBreakdown(resultEntries, accountMap, Set.of(Category.OPERATING_REVENUE)),
                buildBreakdown(resultEntries, accountMap,
                        Set.of(Category.COST_OF_SALES, Category.OPERATING_EXPENSE)),
                analysis,
                operatingIncome,
                nonOperatingIncome,
                calculateMargin(grossProfit, revenue),
                warnings,
                calculateMargin(operatingIncome, revenue),
                buildBreakdown(resultEntries, accountMap, Set.of(Category.NON_OPERATING_INCOME)),
                unclassifiedIncome);
    }

    /** Rubro del estado de resultados de una línea. */
    enum Category {
        OPERATING_REVENUE, NON_OPERATING_INCOME, UNCLASSIFIED_INCOME, COST_OF_SALES, OPERATING_EXPENSE, INVENTORY, OTHER
    }

    static Category classify(String code, Account account) {
        if (code == null) {
            return Category.OTHER;
        }
        if (code.startsWith("41") || code.startsWith("4.1") || code.startsWith("3.1.01")) {
            return Category.OPERATING_REVENUE;
        }
        if (code.equals(AccountConstants.INGRESOS_POR_CLASIFICAR)) {
            return Category.UNCLASSIFIED_INCOME;
        }
        if (code.startsWith("4")) {
            return Category.NON_OPERATING_INCOME;
        }
        if (code.startsWith("51") || code.startsWith("5.1") || code.equals("COSTO_VENTAS")) {
            return Category.COST_OF_SALES;
        }
        if (code.startsWith("5") || code.startsWith("6")) {
            return Category.OPERATING_EXPENSE;
        }
        if (code.startsWith("1103")) { // Existencias (110301) y existencias por clasificar (110399)
            return Category.INVENTORY;
        }
        if (account != null && account.getType() == AccountType.REVENUE) {
            return Category.OPERATING_REVENUE;
        }
        if (account != null && account.getType() == AccountType.EXPENSE) {
            return Category.OPERATING_EXPENSE;
        }
        return Category.OTHER;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    /** Porcentaje con dos decimales (p. ej. 99.35); 0 si el denominador no es positivo. */
    static BigDecimal calculateMargin(BigDecimal numerator, BigDecimal denominator) {
        if (denominator.signum() <= 0)
            return BigDecimal.ZERO;
        return numerator.multiply(BigDecimal.valueOf(100)).divide(denominator, 2, RoundingMode.HALF_UP);
    }

    /** Detalle por cuenta de los rubros pedidos, con la misma clasificación que los totales. */
    private List<IncomeStatementReportDTO.CategoryBreakdown> buildBreakdown(
            List<AccountingEntry> entries,
            Map<String, Account> accountMap,
            Set<Category> categories) {

        Map<String, BigDecimal> amountsByAccount = new HashMap<>();
        Map<String, String> namesByAccount = new HashMap<>();

        for (AccountingEntry entry : entries) {
            for (AccountingEntryLine line : entry.getLines()) {
                Account account = accountMap.get(line.accountCode());
                Category category = classify(line.accountCode(), account);
                if (!categories.contains(category))
                    continue;

                BigDecimal debit = nz(line.debit());
                BigDecimal credit = nz(line.credit());
                boolean income = category == Category.OPERATING_REVENUE
                        || category == Category.NON_OPERATING_INCOME;
                BigDecimal amount = income ? credit.subtract(debit) : debit.subtract(credit);

                amountsByAccount.merge(line.accountCode(), amount, BigDecimal::add);
                namesByAccount.putIfAbsent(line.accountCode(), line.accountName());
            }
        }

        // Calculate total for percentage based on the specific breakdown sum
        BigDecimal total = amountsByAccount.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);

        return amountsByAccount.entrySet().stream()
                .map(entry -> {
                    double percentage = 0;
                    if (total.compareTo(BigDecimal.ZERO) != 0) {
                        percentage = entry.getValue().divide(total, 4, RoundingMode.HALF_UP).doubleValue() * 100;
                    }
                    return new IncomeStatementReportDTO.CategoryBreakdown(
                            namesByAccount.getOrDefault(entry.getKey(), entry.getKey()),
                            entry.getValue(),
                            percentage);
                })
                .sorted((a, b) -> b.amount().compareTo(a.amount())) // Descending
                .collect(Collectors.toList());
    }

    /** Pesos chilenos con separador de miles ("$3.800.000"). */
    static String formatMoney(BigDecimal amount) {
        java.text.NumberFormat format = java.text.NumberFormat.getIntegerInstance(
                java.util.Locale.forLanguageTag("es-CL"));
        return "$" + format.format(amount.setScale(0, RoundingMode.HALF_UP));
    }
}
