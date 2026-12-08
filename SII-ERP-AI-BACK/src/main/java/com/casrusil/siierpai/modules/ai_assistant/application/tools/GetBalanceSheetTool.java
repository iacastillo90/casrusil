package com.casrusil.siierpai.modules.ai_assistant.application.tools;

import com.casrusil.siierpai.modules.accounting.domain.model.BalanceSheetReport;
import com.casrusil.siierpai.modules.accounting.domain.service.BalanceSheetService;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.Tool;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolArguments;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolParameter;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Balance general (activos, pasivos, patrimonio y saldo por cuenta) a una fecha. */
@Component
public class GetBalanceSheetTool implements Tool {

    private final BalanceSheetService balanceSheetService;

    public GetBalanceSheetTool(BalanceSheetService balanceSheetService) {
        this.balanceSheetService = balanceSheetService;
    }

    @Override
    public String name() {
        return "get_balance_sheet";
    }

    @Override
    public String description() {
        return "Balance general a una fecha desde los asientos: total de activos, pasivos y patrimonio, y saldo de "
                + "cada cuenta (caja, clientes, proveedores, IVA crédito y débito, etc.).";
    }

    @Override
    public List<ToolParameter> parameters() {
        return List.of(ToolParameter.date("date", "Fecha de corte; si se omite, hoy.", false));
    }

    @Override
    public Set<String> allowedRoles() {
        return ToolRoles.ACCOUNTING;
    }

    @Override
    public String execute(ToolArguments args) {
        LocalDate date = args.date("date").orElse(LocalDate.now());
        BalanceSheetReport r = balanceSheetService.generateBalanceSheet(CompanyContext.requireCompanyId(), date);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("date", date);
        out.put("totalAssets", ToolJson.clp(r.totalAssets()));
        out.put("totalLiabilities", ToolJson.clp(r.totalLiabilities()));
        out.put("totalEquity", ToolJson.clp(r.totalEquity()));
        out.put("balanced", r.isBalanced());
        out.put("assetAccounts", clpMap(r.assetAccounts()));
        out.put("liabilityAccounts", clpMap(r.liabilityAccounts()));
        out.put("equityAccounts", clpMap(r.equityAccounts()));
        boolean empty = isZero(r.totalAssets()) && isZero(r.totalLiabilities()) && isZero(r.totalEquity());
        if (empty) {
            out.put("note", "No hay saldos contables a esa fecha (sin asientos).");
        }
        return ToolJson.write(out);
    }

    private static Map<String, BigDecimal> clpMap(Map<String, BigDecimal> in) {
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        if (in != null) {
            in.forEach((k, v) -> out.put(k, ToolJson.clp(v)));
        }
        return out;
    }

    private static boolean isZero(BigDecimal v) {
        return v == null || v.signum() == 0;
    }
}
