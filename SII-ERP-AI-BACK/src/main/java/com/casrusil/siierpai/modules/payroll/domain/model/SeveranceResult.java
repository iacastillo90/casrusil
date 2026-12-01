package com.casrusil.siierpai.modules.payroll.domain.model;

import java.math.BigDecimal;

/**
 * Resultado del cálculo de finiquito.
 *
 * @param baseRemuneration        última remuneración mensual usada
 * @param cappedRemuneration      remuneración con tope de 90 UF (art. 172)
 * @param yearsOfService          años computables (con fracción > 6 meses y tope de 11)
 * @param severancePay            indemnización por años de servicio (art. 163)
 * @param noticePay               indemnización sustitutiva del aviso previo
 * @param vacationBusinessDays    días hábiles de feriado (proporcional + pendiente)
 * @param vacationCalendarDays    días corridos equivalentes
 * @param vacationPay             compensación de feriado (art. 73)
 * @param total                   total del finiquito (sin descuentos ni remuneración del mes)
 */
public record SeveranceResult(
        TerminationCause cause,
        BigDecimal baseRemuneration,
        BigDecimal cappedRemuneration,
        int yearsOfService,
        BigDecimal severancePay,
        BigDecimal noticePay,
        BigDecimal vacationBusinessDays,
        BigDecimal vacationCalendarDays,
        BigDecimal vacationPay,
        BigDecimal total) {
}
