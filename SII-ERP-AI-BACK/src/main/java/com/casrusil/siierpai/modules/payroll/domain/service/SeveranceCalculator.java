package com.casrusil.siierpai.modules.payroll.domain.service;

import com.casrusil.siierpai.modules.payroll.domain.model.SeveranceResult;
import com.casrusil.siierpai.modules.payroll.domain.model.TerminationCause;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Period;
import java.util.Set;

/**
 * Finiquito según la causal (Código del Trabajo):
 * <ul>
 *   <li>Indemnización por años de servicio (art. 163): 30 días de la última remuneración
 *       mensual por año y fracción superior a seis meses, tope 330 días (11 años); solo
 *       causales del art. 161 y con al menos un año de servicio.</li>
 *   <li>Sustitutiva del aviso previo (art. 161/162): 30 días de remuneración si no se dio
 *       aviso con 30 días de anticipación; solo causales del art. 161.</li>
 *   <li>Remuneración base con tope de 90 UF del último día del mes anterior al pago (art. 172).</li>
 *   <li>Feriado proporcional (art. 73, criterio DT): 15 días hábiles / 12 por mes, fracción de
 *       mes por día; se convierte a días corridos desde el día siguiente al término sumando
 *       sábados, domingos y feriados; se paga a sueldo / 30 por día corrido (sin tope).</li>
 * </ul>
 * Limitaciones (anotadas en el informe): no calcula feriado progresivo ni el tope
 * especial de los contratos anteriores al 14-08-1981.
 */
public final class SeveranceCalculator {

    private static final MathContext MC = MathContext.DECIMAL64;
    private static final BigDecimal THIRTY = BigDecimal.valueOf(30);
    private static final BigDecimal DAYS_PER_MONTH = new BigDecimal("1.25"); // 15 / 12
    private static final int MAX_YEARS = 11;

    public SeveranceResult calculate(LocalDate hireDate, LocalDate terminationDate, TerminationCause cause,
            boolean noticeGiven, BigDecimal monthlyRemuneration, BigDecimal ufPreviousMonthEnd,
            BigDecimal severanceCapUf, BigDecimal pendingVacationDays, Set<LocalDate> holidays) {
        if (hireDate == null || terminationDate == null || terminationDate.isBefore(hireDate)) {
            throw new IllegalArgumentException("Fechas de contrato inválidas");
        }
        if (monthlyRemuneration == null || monthlyRemuneration.signum() <= 0) {
            throw new IllegalArgumentException("La remuneración mensual debe ser mayor que cero");
        }
        if (ufPreviousMonthEnd == null || ufPreviousMonthEnd.signum() <= 0) {
            throw new IllegalArgumentException("Falta el valor de la UF del último día del mes anterior al pago");
        }
        monthlyRemuneration = peso(monthlyRemuneration);
        BigDecimal capped = monthlyRemuneration.min(peso(severanceCapUf.multiply(ufPreviousMonthEnd)));

        Period service = Period.between(hireDate, terminationDate.plusDays(1));
        int years = service.getYears();
        boolean fractionOverSix = service.getMonths() > 6 || (service.getMonths() == 6 && service.getDays() > 0);
        int computable = Math.min(MAX_YEARS, years + (fractionOverSix ? 1 : 0));

        BigDecimal severance = BigDecimal.ZERO;
        BigDecimal notice = BigDecimal.ZERO;
        if (cause.grantsSeverance()) {
            if (years >= 1) {
                severance = capped.multiply(BigDecimal.valueOf(computable));
            }
            if (!noticeGiven) {
                notice = capped;
            }
        }

        BigDecimal businessDays = proportionalVacationDays(hireDate, terminationDate)
                .add(pendingVacationDays == null ? BigDecimal.ZERO : pendingVacationDays);
        BigDecimal calendarDays = toCalendarDays(businessDays, terminationDate, holidays == null ? Set.of() : holidays);
        BigDecimal vacationPay = peso(monthlyRemuneration.divide(THIRTY, MC).multiply(calendarDays));

        BigDecimal total = severance.add(notice).add(vacationPay);
        return new SeveranceResult(cause, monthlyRemuneration, capped, cause.grantsSeverance() && years >= 1 ? computable : 0,
                severance, notice, businessDays.setScale(2, RoundingMode.HALF_UP),
                calendarDays.setScale(2, RoundingMode.HALF_UP), vacationPay, total);
    }

    /** Días hábiles de feriado proporcional desde el último aniversario del contrato. */
    BigDecimal proportionalVacationDays(LocalDate hireDate, LocalDate terminationDate) {
        Period sinceHire = Period.between(hireDate, terminationDate.plusDays(1));
        LocalDate lastAnniversary = hireDate.plusYears(sinceHire.getYears());
        Period partial = Period.between(lastAnniversary, terminationDate.plusDays(1));
        BigDecimal months = BigDecimal.valueOf(partial.getMonths());
        BigDecimal days = BigDecimal.valueOf(partial.getDays());
        return DAYS_PER_MONTH.multiply(months).add(DAYS_PER_MONTH.multiply(days).divide(THIRTY, MC));
    }

    /**
     * Convierte días hábiles a corridos contando desde el día siguiente al término y
     * sumando los sábados, domingos y feriados que caen dentro del período.
     */
    BigDecimal toCalendarDays(BigDecimal businessDays, LocalDate terminationDate, Set<LocalDate> holidays) {
        BigDecimal remaining = businessDays;
        BigDecimal calendar = BigDecimal.ZERO;
        LocalDate day = terminationDate.plusDays(1);
        while (remaining.compareTo(BigDecimal.ONE) >= 0) {
            boolean nonWorking = day.getDayOfWeek() == DayOfWeek.SATURDAY
                    || day.getDayOfWeek() == DayOfWeek.SUNDAY || holidays.contains(day);
            if (!nonWorking) {
                remaining = remaining.subtract(BigDecimal.ONE);
            }
            calendar = calendar.add(BigDecimal.ONE);
            day = day.plusDays(1);
        }
        return calendar.add(remaining);
    }

    private static BigDecimal peso(BigDecimal v) {
        return v.setScale(0, RoundingMode.HALF_UP);
    }
}
