package com.casrusil.siierpai.modules.ai_assistant.application.tools;

import com.casrusil.siierpai.modules.ai_assistant.domain.model.Tool;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolArguments;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolParameter;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.SearchInvoicesUseCase;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Totales de ventas o de compras de un mes, calculados en el servidor.
 *
 * <p>Reemplaza a {@code get_sales_report}, que sumaba ventas y compras juntas (la
 * "trampa de diseño" de los evals): aquí el tipo de transacción es obligatorio.
 * Las notas de crédito restan.
 */
@Component
public class GetInvoiceTotalsTool implements Tool {

    private final SearchInvoicesUseCase searchInvoicesUseCase;

    public GetInvoiceTotalsTool(SearchInvoicesUseCase searchInvoicesUseCase) {
        this.searchInvoicesUseCase = searchInvoicesUseCase;
    }

    @Override
    public String name() {
        return "get_invoice_totals";
    }

    @Override
    public String description() {
        return "Totales de VENTAS o de COMPRAS de un mes desde los documentos: cantidad, neto afecto, neto exento, "
                + "IVA, total, totales por cliente o proveedor y documentos por estado en el SII. Las notas de crédito restan. "
                + "Úsala para IVA débito (ventas) e IVA crédito (compras) según documentos.";
    }

    @Override
    public List<ToolParameter> parameters() {
        return List.of(
                ToolParameter.period("Mes a totalizar.", true),
                ToolParameter.enumeration("transaction_type", "SALE = ventas, PURCHASE = compras.", true, "SALE",
                        "PURCHASE"));
    }

    @Override
    public Set<String> allowedRoles() {
        return ToolRoles.INVOICES;
    }

    @Override
    public String execute(ToolArguments args) {
        YearMonth period = args.period("period").orElseThrow();
        TransactionType type = TransactionType.valueOf(args.string("transaction_type").orElseThrow());
        LocalDate from = period.atDay(1);
        LocalDate to = period.atEndOfMonth();

        List<Invoice> docs = searchInvoicesUseCase.getInvoicesByCompany(CompanyContext.requireCompanyId()).stream()
                .filter(inv -> inv.getTransactionType() == type)
                .filter(inv -> inv.getDate() != null && !inv.getDate().isBefore(from) && !inv.getDate().isAfter(to))
                .toList();

        BigDecimal netTaxable = BigDecimal.ZERO;
        BigDecimal netExempt = BigDecimal.ZERO;
        BigDecimal vat = BigDecimal.ZERO;
        BigDecimal total = BigDecimal.ZERO;
        Map<String, BigDecimal[]> byCounterparty = new TreeMap<>();
        Map<String, Integer> bySiiStatus = new TreeMap<>();
        Map<Integer, Integer> byDteType = new TreeMap<>();

        for (Invoice inv : docs) {
            BigDecimal sign = isCreditNote(inv.getType()) ? BigDecimal.ONE.negate() : BigDecimal.ONE;
            BigDecimal net = nz(inv.getNetAmount()).multiply(sign);
            BigDecimal tax = nz(inv.getTaxAmount()).multiply(sign);
            BigDecimal tot = nz(inv.getTotalAmount()).multiply(sign);
            if (inv.getType() != null && inv.getType().isExento()) {
                netExempt = netExempt.add(net);
            } else {
                netTaxable = netTaxable.add(net);
            }
            vat = vat.add(tax);
            total = total.add(tot);
            String cp = SearchInvoicesTool.counterpartyName(inv);
            BigDecimal[] acc = byCounterparty.computeIfAbsent(cp == null ? "(sin nombre)" : cp,
                    k -> new BigDecimal[] { BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO });
            acc[0] = acc[0].add(net);
            acc[1] = acc[1].add(tot);
            acc[2] = acc[2].add(BigDecimal.ONE);
            bySiiStatus.merge(String.valueOf(inv.getDteStatus()), 1, Integer::sum);
            if (inv.getType() != null) {
                byDteType.merge(inv.getType().getCode(), 1, Integer::sum);
            }
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("period", period.toString());
        out.put("transactionType", type);
        out.put("documentCount", docs.size());
        out.put("netTaxable", ToolJson.clp(netTaxable));
        out.put("netExempt", ToolJson.clp(netExempt));
        out.put("netTotal", ToolJson.clp(netTaxable.add(netExempt)));
        out.put(type == TransactionType.SALE ? "vatDebit" : "vatCredit", ToolJson.clp(vat));
        out.put("grossTotal", ToolJson.clp(total));
        out.put("byCounterparty", byCounterparty.entrySet().stream()
                .sorted(Comparator.comparing((Map.Entry<String, BigDecimal[]> e) -> e.getValue()[1]).reversed())
                .map(e -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("name", e.getKey());
                    row.put("documents", e.getValue()[2].intValue());
                    row.put("net", ToolJson.clp(e.getValue()[0]));
                    row.put("total", ToolJson.clp(e.getValue()[1]));
                    return row;
                }).toList());
        out.put("documentsBySiiStatus", bySiiStatus);
        out.put("documentsByDteType", byDteType);
        if (docs.isEmpty()) {
            out.put("note", "No hay documentos de este tipo en el período.");
        }
        return ToolJson.write(out);
    }

    private static boolean isCreditNote(InvoiceType type) {
        return type == InvoiceType.NOTA_CREDITO_ELECTRONICA || type == InvoiceType.NOTA_CREDITO_EXPORTACION_ELECTRONICA;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
