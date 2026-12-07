package com.casrusil.siierpai.modules.ai_assistant.application.tools;

import com.casrusil.siierpai.modules.accounting.domain.service.PeriodClosingService;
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

/** Si un período contable está cerrado o abierto. */
@Component
public class GetPeriodStatusTool implements Tool {

    private final PeriodClosingService periodClosingService;

    public GetPeriodStatusTool(PeriodClosingService periodClosingService) {
        this.periodClosingService = periodClosingService;
    }

    @Override
    public String name() {
        return "get_period_status";
    }

    @Override
    public String description() {
        return "Indica si un período contable (mes) está cerrado o abierto.";
    }

    @Override
    public List<ToolParameter> parameters() {
        return List.of(ToolParameter.period("Período a consultar.", true));
    }

    @Override
    public Set<String> allowedRoles() {
        return ToolRoles.ACCOUNTING;
    }

    @Override
    public String execute(ToolArguments args) {
        YearMonth period = args.period("period").orElseThrow();
        boolean closed = periodClosingService.isPeriodClosed(CompanyContext.requireCompanyId(), period);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("period", period.toString());
        out.put("closed", closed);
        out.put("status", closed ? "CERRADO" : "ABIERTO");
        return ToolJson.write(out);
    }
}
