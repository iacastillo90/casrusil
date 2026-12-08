package com.casrusil.siierpai.modules.ai_assistant.application.tools;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.Tool;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolArguments;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolParameter;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Resumen del libro diario de un mes: cantidad de asientos y sumas del debe y el haber. */
@Component
public class GetJournalSummaryTool implements Tool {

    private final AccountingEntryRepository entryRepository;

    public GetJournalSummaryTool(AccountingEntryRepository entryRepository) {
        this.entryRepository = entryRepository;
    }

    @Override
    public String name() {
        return "get_journal_summary";
    }

    @Override
    public String description() {
        return "Resumen del libro diario de un mes: cantidad de asientos, suma del debe, suma del haber, si cuadra, "
                + "y la lista de asientos (fecha, glosa, monto).";
    }

    @Override
    public List<ToolParameter> parameters() {
        return List.of(ToolParameter.period("Mes del libro diario.", true));
    }

    @Override
    public Set<String> allowedRoles() {
        return ToolRoles.ACCOUNTING;
    }

    @Override
    public String execute(ToolArguments args) {
        YearMonth period = args.period("period").orElseThrow();
        List<AccountingEntry> entries = entryRepository.findByCompanyIdAndEntryDateBetween(
                CompanyContext.requireCompanyId(), period.atDay(1), period.atEndOfMonth());
        BigDecimal debit = BigDecimal.ZERO;
        BigDecimal credit = BigDecimal.ZERO;
        for (AccountingEntry e : entries) {
            for (AccountingEntryLine l : e.getLines()) {
                debit = debit.add(l.debit() == null ? BigDecimal.ZERO : l.debit());
                credit = credit.add(l.credit() == null ? BigDecimal.ZERO : l.credit());
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("period", period.toString());
        out.put("entryCount", entries.size());
        out.put("totalDebit", ToolJson.clp(debit));
        out.put("totalCredit", ToolJson.clp(credit));
        out.put("balanced", debit.compareTo(credit) == 0);
        out.put("entries", entries.stream().limit(100).map(e -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("date", e.getEntryDate());
            row.put("description", e.getDescription());
            row.put("amount", ToolJson.clp(e.getTotalDebit()));
            return row;
        }).toList());
        if (entries.isEmpty()) {
            out.put("note", "No hay asientos contables en el período.");
        }
        return ToolJson.write(out);
    }
}
