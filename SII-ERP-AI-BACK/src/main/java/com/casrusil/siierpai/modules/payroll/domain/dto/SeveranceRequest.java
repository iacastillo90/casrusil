package com.casrusil.siierpai.modules.payroll.domain.dto;

import com.casrusil.siierpai.modules.payroll.domain.model.TerminationCause;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Datos para calcular un finiquito. La empresa sale del JWT. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SeveranceRequest {
    @NotNull
    private Long employeeId;
    @NotNull
    private LocalDate terminationDate;
    @NotNull
    private TerminationCause cause;
    /** true si el empleador dio aviso con 30 días de anticipación. */
    private boolean noticeGiven;
    /** Última remuneración mensual (art. 172). Si falta: sueldo base + colación + movilización. */
    private BigDecimal lastMonthlyRemuneration;
    /** UF del último día del mes anterior al pago (art. 172). Obligatoria. */
    @NotNull
    private BigDecimal ufValue;
    /** Días hábiles de feriado de períodos anteriores aún no usados. */
    private BigDecimal pendingVacationDays;
    /** Feriados legales entre el término y el fin del feriado proporcional. */
    private List<LocalDate> holidays;
}
