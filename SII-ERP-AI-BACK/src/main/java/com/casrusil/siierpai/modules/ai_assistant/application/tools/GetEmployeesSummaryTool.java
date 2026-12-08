package com.casrusil.siierpai.modules.ai_assistant.application.tools;

import com.casrusil.siierpai.modules.ai_assistant.domain.model.Tool;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolArguments;
import com.casrusil.siierpai.modules.payroll.domain.dto.EmployeeResponse;
import com.casrusil.siierpai.modules.payroll.application.service.PayrollUseCase;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Dotación: empleados, sueldo base y suma de sueldos base. No calcula liquidaciones. */
@Component
public class GetEmployeesSummaryTool implements Tool {

    private final PayrollUseCase payrollUseCase;

    public GetEmployeesSummaryTool(PayrollUseCase payrollUseCase) {
        this.payrollUseCase = payrollUseCase;
    }

    @Override
    public String name() {
        return "get_employees_summary";
    }

    @Override
    public String description() {
        return "Empleados de la empresa con nombre, AFP, salud y sueldo base, y la suma de sueldos base. "
                + "No entrega liquidaciones ni sueldos líquidos.";
    }

    @Override
    public Set<String> allowedRoles() {
        return ToolRoles.PAYROLL;
    }

    @Override
    public String execute(ToolArguments args) {
        List<EmployeeResponse> employees = payrollUseCase
                .getEmployees(CompanyContext.requireCompanyId().value().toString());
        BigDecimal totalBase = employees.stream()
                .map(e -> e.base() == null ? BigDecimal.ZERO : e.base())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("employeeCount", employees.size());
        out.put("totalBaseSalary", ToolJson.clp(totalBase));
        out.put("employees", employees.stream().map(e -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", e.name());
            row.put("afp", e.afp());
            row.put("health", e.isapre());
            row.put("baseSalary", ToolJson.clp(e.base()));
            return row;
        }).toList());
        if (employees.isEmpty()) {
            out.put("note", "No hay empleados registrados.");
        }
        return ToolJson.write(out);
    }
}
