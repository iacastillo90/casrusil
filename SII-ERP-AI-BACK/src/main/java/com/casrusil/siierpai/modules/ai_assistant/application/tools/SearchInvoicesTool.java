package com.casrusil.siierpai.modules.ai_assistant.application.tools;

import com.casrusil.siierpai.modules.ai_assistant.domain.model.Tool;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolArguments;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolParameter;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.SearchInvoicesUseCase;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Busca documentos tributarios de la empresa de la sesión, con filtros.
 * Siempre distingue ventas de compras.
 */
@Component
public class SearchInvoicesTool implements Tool {

    static final int MAX_RESULTS = 50;

    private final SearchInvoicesUseCase searchInvoicesUseCase;

    public SearchInvoicesTool(SearchInvoicesUseCase searchInvoicesUseCase) {
        this.searchInvoicesUseCase = searchInvoicesUseCase;
    }

    @Override
    public String name() {
        return "search_invoices";
    }

    @Override
    public String description() {
        return "Busca facturas y otros documentos tributarios de la empresa. Devuelve folio, tipo, venta o compra, "
                + "fecha, contraparte, neto, IVA, total y estado en el SII. Para totales usa get_invoice_totals.";
    }

    @Override
    public List<ToolParameter> parameters() {
        return List.of(
                ToolParameter.enumeration("transaction_type", "SALE = ventas emitidas, PURCHASE = compras recibidas.",
                        false, "SALE", "PURCHASE"),
                ToolParameter.period("Mes del documento.", false),
                ToolParameter.integer("folio", "Folio exacto del documento.", false),
                ToolParameter.string("counterparty", "Parte del nombre o RUT del cliente o proveedor.", false));
    }

    @Override
    public Set<String> allowedRoles() {
        return ToolRoles.INVOICES;
    }

    @Override
    public String execute(ToolArguments args) {
        Stream<Invoice> stream = searchInvoicesUseCase.getInvoicesByCompany(CompanyContext.requireCompanyId()).stream();

        if (args.has("transaction_type")) {
            TransactionType type = TransactionType.valueOf(args.string("transaction_type").orElseThrow());
            stream = stream.filter(inv -> type == inv.getTransactionType());
        }
        if (args.has("period")) {
            YearMonth period = args.period("period").orElseThrow();
            LocalDate from = period.atDay(1);
            LocalDate to = period.atEndOfMonth();
            stream = stream.filter(inv -> inv.getDate() != null && !inv.getDate().isBefore(from)
                    && !inv.getDate().isAfter(to));
        }
        if (args.has("folio")) {
            long folio = args.integer("folio").orElseThrow();
            stream = stream.filter(inv -> inv.getFolio() != null && inv.getFolio() == folio);
        }
        if (args.has("counterparty")) {
            String q = args.string("counterparty").orElseThrow().toLowerCase(Locale.ROOT);
            stream = stream.filter(inv -> contains(counterpartyName(inv), q) || contains(counterpartyRut(inv), q));
        }

        List<Invoice> found = stream
                .sorted(Comparator.comparing(Invoice::getDate, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Invoice::getFolio, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("count", found.size());
        out.put("truncated", found.size() > MAX_RESULTS);
        out.put("invoices", found.stream().limit(MAX_RESULTS).map(SearchInvoicesTool::toRow).toList());
        if (found.isEmpty()) {
            out.put("note", "No hay documentos que cumplan el filtro.");
        }
        return ToolJson.write(out);
    }

    static Map<String, Object> toRow(Invoice inv) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("folio", inv.getFolio());
        row.put("dteType", inv.getType() != null ? inv.getType().getCode() : null);
        row.put("dteTypeName", inv.getType() != null ? inv.getType().getDescription() : null);
        row.put("transactionType", inv.getTransactionType());
        row.put("date", inv.getDate());
        row.put("counterparty", counterpartyName(inv));
        row.put("counterpartyRut", counterpartyRut(inv));
        row.put("net", ToolJson.clp(inv.getNetAmount()));
        row.put("vat", ToolJson.clp(inv.getTaxAmount()));
        row.put("total", ToolJson.clp(inv.getTotalAmount()));
        row.put("siiStatus", inv.getDteStatus());
        row.put("origin", inv.getOrigin());
        row.put("dueDate", inv.getDueDate());
        return row;
    }

    static String counterpartyName(Invoice inv) {
        if (inv.getBusinessName() != null && !inv.getBusinessName().isBlank()) {
            return inv.getBusinessName();
        }
        return inv.getReceiverName();
    }

    static String counterpartyRut(Invoice inv) {
        return inv.getTransactionType() == TransactionType.PURCHASE ? inv.getIssuerRut() : inv.getReceiverRut();
    }

    private static boolean contains(String value, String q) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(q);
    }
}
