package com.casrusil.siierpai.modules.ai_assistant.application.tools;

import com.casrusil.siierpai.modules.ai_assistant.domain.model.Tool;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolArguments;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolParameter;
import com.casrusil.siierpai.modules.treasury.application.service.CashManagementService;
import com.casrusil.siierpai.modules.treasury.domain.model.CashTransaction;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Movimientos de caja registrados (reales, no proyectados) y su saldo neto. */
@Component
public class GetCashMovementsTool implements Tool {

    private final CashManagementService cashManagementService;

    public GetCashMovementsTool(CashManagementService cashManagementService) {
        this.cashManagementService = cashManagementService;
    }

    @Override
    public String name() {
        return "get_cash_movements";
    }

    @Override
    public String description() {
        return "Movimientos de caja registrados por la empresa (entradas positivas, salidas negativas), con total de "
                + "entradas, total de salidas y saldo neto de los movimientos. No es una proyección.";
    }

    @Override
    public List<ToolParameter> parameters() {
        return List.of(ToolParameter.period("Mes a consultar; si se omite, todos los movimientos.", false));
    }

    @Override
    public Set<String> allowedRoles() {
        return ToolRoles.TREASURY;
    }

    @Override
    public String execute(ToolArguments args) {
        List<CashTransaction> all = cashManagementService.listCashTransactions(CompanyContext.requireCompanyId());
        List<CashTransaction> list = args.period("period")
                .map(p -> all.stream().filter(t -> t.getDate() != null && YearMonth.from(t.getDate()).equals(p))
                        .toList())
                .orElse(all).stream()
                .sorted(Comparator.comparing(CashTransaction::getDate, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        BigDecimal in = BigDecimal.ZERO;
        BigDecimal outflow = BigDecimal.ZERO;
        for (CashTransaction t : list) {
            BigDecimal a = t.getAmount() == null ? BigDecimal.ZERO : t.getAmount();
            if (a.signum() >= 0) {
                in = in.add(a);
            } else {
                outflow = outflow.add(a.negate());
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("period", args.string("period").orElse("todos"));
        out.put("movementCount", list.size());
        out.put("totalIn", ToolJson.clp(in));
        out.put("totalOut", ToolJson.clp(outflow));
        out.put("netBalance", ToolJson.clp(in.subtract(outflow)));
        out.put("movements", list.stream().limit(100).map(t -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("date", t.getDate());
            row.put("description", t.getDescription());
            row.put("amount", ToolJson.clp(t.getAmount()));
            row.put("currency", t.getCurrency());
            return row;
        }).toList());
        if (list.isEmpty()) {
            out.put("note", "No hay movimientos de caja registrados.");
        }
        return ToolJson.write(out);
    }
}
