package com.casrusil.siierpai.modules.ai_assistant.application.tools;

import com.casrusil.siierpai.modules.accounting.domain.model.F29Report;
import com.casrusil.siierpai.modules.accounting.domain.service.F29CalculatorService;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.Tool;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolArguments;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolParameter;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.stereotype.Component;

import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * F29 del período, el mismo que muestra la pantalla (desde asientos contables).
 */
@Component
public class CalculateF29Tool implements Tool {

    private final F29CalculatorService f29CalculatorService;

    public CalculateF29Tool(F29CalculatorService f29CalculatorService) {
        this.f29CalculatorService = f29CalculatorService;
    }

    @Override
    public String name() {
        return "calculate_f29";
    }

    @Override
    public String description() {
        return "Calcula el F29 (declaración mensual de IVA) del período desde la contabilidad, igual que la pantalla F29: "
                + "IVA débito (538), IVA crédito (520), IVA a pagar (089), ventas netas, retención de honorarios (151), "
                + "PPM (062) si hay perfil tributario, y total a pagar, con el detalle por código.";
    }

    @Override
    public List<ToolParameter> parameters() {
        return List.of(ToolParameter.period("Período a declarar.", true));
    }

    @Override
    public Set<String> allowedRoles() {
        return ToolRoles.ACCOUNTING;
    }

    @Override
    public String execute(ToolArguments args) {
        YearMonth period = args.period("period").orElseThrow();
        F29Report r = f29CalculatorService.calculateF29(CompanyContext.requireCompanyId(), period);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("period", period.toString());
        out.put("salesTaxable", ToolJson.clp(r.totalSalesTaxable()));
        out.put("salesExempt", ToolJson.clp(r.totalSalesExempt()));
        out.put("purchasesTaxable", ToolJson.clp(r.totalPurchasesTaxable()));
        out.put("purchasesExempt", ToolJson.clp(r.totalPurchasesExempt()));
        out.put("vatDebit", ToolJson.clp(r.vatDebit()));
        out.put("vatCredit", ToolJson.clp(r.vatCredit()));
        out.put("vatPayable", ToolJson.clp(r.vatPayable()));
        out.put("vatRecoverable", ToolJson.clp(r.vatRecoverable()));
        out.put("feeWithholding", ToolJson.clp(r.feeWithholding()));
        out.put("totalPayable", ToolJson.clp(r.totalPayable()));
        out.put("lines", r.details() == null ? List.of()
                : r.details().stream().map(l -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("code", l.code());
                    row.put("description", l.description());
                    row.put("amount", ToolJson.clp(l.amount()));
                    return row;
                }).toList());
        out.put("source", "Asientos contables del período (no documentos sin contabilizar).");
        return ToolJson.write(out);
    }
}
