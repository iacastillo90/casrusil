package com.casrusil.siierpai.modules.invoicing.infrastructure.adapter.in.rest;

import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.treasury.domain.port.in.OpenDocumentsUseCase;
import com.casrusil.siierpai.modules.treasury.domain.port.in.OpenDocumentsUseCase.ReceivablesSummary;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * DTO para métricas del dashboard financiero.
 * Contiene KPIs pre-calculados para evitar múltiples llamadas al backend
 * y reducir el tráfico de red.
 */
public record DashboardMetricsDto(
        double currentMonthSales,
        double currentMonthVat,
        int currentMonthCount,
        double previousMonthSales,
        Double salesDeltaPct,
        int pendingCount,
        double pendingTotal,
        double averageTicket,
        List<MonthlySalesPoint> monthlySales,
        /** B34: ventas abiertas sin asiento (p. ej. folios que el SII aún no acepta); no van en pendingCount. */
        int unpostedCount,
        /** B34: saldo de esas ventas sin asiento; no va en pendingTotal. */
        double unpostedTotal
) {
    /**
     * @param invoices    documentos de la empresa (ventas del mes, del mes anterior y gráfico)
     * @param receivables "Facturas pendientes" con el criterio de la tesorería
     *                    ({@link OpenDocumentsUseCase#receivables}): solo ventas con asiento y por su
     *                    saldo pendiente, como la proyección de /treasury
     */
    public static DashboardMetricsDto from(List<Invoice> invoices, ReceivablesSummary receivables) {
        LocalDate now = LocalDate.now();
        YearMonth currentMonth = YearMonth.from(now);
        YearMonth previousMonth = currentMonth.minusMonths(1);

        // Filter sales only (transactionType == SALE)
        List<Invoice> sales = invoices.stream()
                .filter(i -> i.getTransactionType() == TransactionType.SALE)
                .collect(Collectors.toList());

        // Current month metrics
        List<Invoice> currentMonthInvoices = sales.stream()
                .filter(i -> YearMonth.from(i.getDate()).equals(currentMonth))
                .collect(Collectors.toList());

        BigDecimal currentMonthSales = currentMonthInvoices.stream()
                .map(Invoice::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal currentMonthVat = currentMonthInvoices.stream()
                .map(Invoice::getTaxAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        int currentMonthCount = currentMonthInvoices.size();

        // Previous month metrics
        List<Invoice> previousMonthInvoices = sales.stream()
                .filter(i -> YearMonth.from(i.getDate()).equals(previousMonth))
                .collect(Collectors.toList());

        BigDecimal previousMonthSales = previousMonthInvoices.stream()
                .map(Invoice::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // Sales delta percentage
        Double salesDeltaPct = previousMonthSales.compareTo(BigDecimal.ZERO) > 0
                ? currentMonthSales.subtract(previousMonthSales)
                        .divide(previousMonthSales, 4, java.math.RoundingMode.HALF_UP)
                        .multiply(BigDecimal.valueOf(100))
                        .doubleValue()
                : null;

        // Facturas pendientes de cobro (B8: solo ventas; H6/B34: solo con asiento y por su saldo
        // pendiente). El criterio es el de la tesorería: no se repite aquí.
        int pendingCount = receivables.count();
        BigDecimal pendingTotal = receivables.total();

        // Average ticket
        BigDecimal averageTicket = currentMonthCount > 0
                ? currentMonthSales.divide(BigDecimal.valueOf(currentMonthCount), 2, java.math.RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        // Monthly sales (last 12 months)
        List<MonthlySalesPoint> monthlySales = calculateMonthlySales(sales, now);

        return new DashboardMetricsDto(
                currentMonthSales.doubleValue(),
                currentMonthVat.doubleValue(),
                currentMonthCount,
                previousMonthSales.doubleValue(),
                salesDeltaPct,
                pendingCount,
                pendingTotal.doubleValue(),
                averageTicket.doubleValue(),
                monthlySales,
                receivables.unpostedCount(),
                receivables.unpostedTotal().doubleValue()
        );
    }

    private static List<MonthlySalesPoint> calculateMonthlySales(List<Invoice> sales, LocalDate now) {
        List<MonthlySalesPoint> points = new java.util.ArrayList<>();
        String[] monthNames = {"Ene", "Feb", "Mar", "Abr", "May", "Jun", "Jul", "Ago", "Sep", "Oct", "Nov", "Dic"};
        for (int idx = 11; idx >= 0; idx--) {
            YearMonth month = YearMonth.from(now).minusMonths(idx);
            BigDecimal total = sales.stream()
                    .filter(inv -> YearMonth.from(inv.getDate()).equals(month))
                    .map(Invoice::getTotalAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            String monthLabel = monthNames[month.getMonthValue() - 1];

            points.add(new MonthlySalesPoint(monthLabel, total.doubleValue()));
        }
        return points;
    }

    public record MonthlySalesPoint(String name, double total) {}
}