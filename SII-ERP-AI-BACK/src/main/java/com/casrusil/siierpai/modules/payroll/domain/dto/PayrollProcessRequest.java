package com.casrusil.siierpai.modules.payroll.domain.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PayrollProcessRequest {
    private int year;
    private int month;
    /** Variables del mes por trabajador (días trabajados, horas extra, bonos). Opcional. */
    private java.util.List<com.casrusil.siierpai.modules.payroll.domain.model.PayrollVariables> variables;
}
