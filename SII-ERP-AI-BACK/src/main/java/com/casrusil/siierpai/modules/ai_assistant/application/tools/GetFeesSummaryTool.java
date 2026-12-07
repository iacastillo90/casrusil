package com.casrusil.siierpai.modules.ai_assistant.application.tools;

import com.casrusil.siierpai.modules.ai_assistant.domain.model.Tool;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolArguments;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolParameter;
import com.casrusil.siierpai.modules.fees.application.service.FeeReceiptService;
import com.casrusil.siierpai.modules.fees.domain.model.FeeReceipt;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Boletas de honorarios recibidas en un mes: bruto, retención y líquido. */
@Component
public class GetFeesSummaryTool implements Tool {

    private final FeeReceiptService feeReceiptService;

    public GetFeesSummaryTool(FeeReceiptService feeReceiptService) {
        this.feeReceiptService = feeReceiptService;
    }

    @Override
    public String name() {
        return "get_fees_summary";
    }

    @Override
    public String description() {
        return "Boletas de honorarios recibidas en un mes: cantidad, total bruto, total retenido y total líquido, "
                + "con el detalle de cada boleta.";
    }

    @Override
    public List<ToolParameter> parameters() {
        return List.of(ToolParameter.period("Mes de emisión de las boletas.", true));
    }

    @Override
    public Set<String> allowedRoles() {
        return ToolRoles.FEES;
    }

    @Override
    public String execute(ToolArguments args) {
        YearMonth period = args.period("period").orElseThrow();
        List<FeeReceipt> fees = feeReceiptService.listFees(CompanyContext.requireCompanyId(), period.getYear())
                .stream()
                .filter(f -> f.getIssueDate() != null && YearMonth.from(f.getIssueDate()).equals(period))
                .toList();
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal retention = BigDecimal.ZERO;
        BigDecimal net = BigDecimal.ZERO;
        for (FeeReceipt f : fees) {
            gross = gross.add(f.getGrossAmount() == null ? BigDecimal.ZERO : f.getGrossAmount());
            retention = retention.add(f.getRetentionAmount() == null ? BigDecimal.ZERO : f.getRetentionAmount());
            net = net.add(f.getNetAmount() == null ? BigDecimal.ZERO : f.getNetAmount());
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("period", period.toString());
        out.put("receiptCount", fees.size());
        out.put("totalGross", ToolJson.clp(gross));
        out.put("totalRetention", ToolJson.clp(retention));
        out.put("totalNet", ToolJson.clp(net));
        out.put("receipts", fees.stream().map(f -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("folio", f.getFolio());
            row.put("issuer", f.getIssuerName());
            row.put("date", f.getIssueDate());
            row.put("gross", ToolJson.clp(f.getGrossAmount()));
            row.put("retention", ToolJson.clp(f.getRetentionAmount()));
            row.put("net", ToolJson.clp(f.getNetAmount()));
            return row;
        }).toList());
        if (fees.isEmpty()) {
            out.put("note", "No hay boletas de honorarios en el período.");
        }
        return ToolJson.write(out);
    }
}
