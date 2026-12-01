package com.casrusil.siierpai.modules.payroll.domain.service;

import com.casrusil.siierpai.modules.payroll.domain.model.SeveranceResult;
import com.casrusil.siierpai.modules.payroll.domain.model.TerminationCause;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SeveranceCalculatorTest {

    private static final BigDecimal UF = new BigDecimal("41247.63"); // UF 31-10-2026
    private static final BigDecimal CAP = new BigDecimal("90");

    private final SeveranceCalculator calc = new SeveranceCalculator();

    private SeveranceResult run(LocalDate hire, LocalDate end, TerminationCause cause, boolean notice, String rem) {
        return calc.calculate(hire, end, cause, notice, new BigDecimal(rem), UF, CAP, BigDecimal.ZERO, Set.of());
    }

    @Test
    void businessNeedsWithoutNoticePaysYearsAndNotice() {
        // 01-03-2020 → 30-11-2026: 6 años 9 meses → 7 años (fracción > 6 meses)
        SeveranceResult r = run(LocalDate.of(2020, 3, 1), LocalDate.of(2026, 11, 30),
                TerminationCause.BUSINESS_NEEDS, false, "1000000");
        assertEquals(7, r.yearsOfService());
        assertEquals(0, new BigDecimal("7000000").compareTo(r.severancePay()));
        assertEquals(0, new BigDecimal("1000000").compareTo(r.noticePay()));
    }

    @Test
    void fractionOfExactlySixMonthsDoesNotAddAYear() {
        // 01-06-2023 → 30-11-2026: 3 años 6 meses exactos
        SeveranceResult r = run(LocalDate.of(2023, 6, 1), LocalDate.of(2026, 11, 30),
                TerminationCause.BUSINESS_NEEDS, true, "800000");
        assertEquals(3, r.yearsOfService());
        assertEquals(0, BigDecimal.ZERO.compareTo(r.noticePay()), "con aviso no hay sustitutiva");
    }

    @Test
    void yearsAreCappedAt11() {
        SeveranceResult r = run(LocalDate.of(2005, 1, 1), LocalDate.of(2026, 11, 30),
                TerminationCause.BUSINESS_NEEDS, true, "1000000");
        assertEquals(11, r.yearsOfService());
        assertEquals(0, new BigDecimal("11000000").compareTo(r.severancePay()));
    }

    @Test
    void remunerationIsCappedAt90Uf() {
        // 90 × 41.247,63 = 3.712.286,7 → 3.712.287
        SeveranceResult r = run(LocalDate.of(2024, 1, 1), LocalDate.of(2026, 11, 30),
                TerminationCause.EMPLOYER_NOTICE, false, "5000000");
        assertEquals(0, new BigDecimal("3712287").compareTo(r.cappedRemuneration()));
        assertEquals(0, new BigDecimal("3712287").compareTo(r.noticePay()));
    }

    @Test
    void lessThanOneYearHasNoYearsIndemnity() {
        SeveranceResult r = run(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 11, 30),
                TerminationCause.BUSINESS_NEEDS, false, "900000");
        assertEquals(0, BigDecimal.ZERO.compareTo(r.severancePay()));
        assertEquals(0, new BigDecimal("900000").compareTo(r.noticePay()));
    }

    @Test
    void resignationAndDisciplinaryDismissalOnlyPayVacation() {
        for (TerminationCause cause : new TerminationCause[] { TerminationCause.RESIGNATION,
                TerminationCause.DISCIPLINARY_DISMISSAL, TerminationCause.END_OF_TERM, TerminationCause.MUTUAL_AGREEMENT }) {
            SeveranceResult r = run(LocalDate.of(2020, 3, 1), LocalDate.of(2026, 11, 30), cause, false, "1000000");
            assertEquals(0, BigDecimal.ZERO.compareTo(r.severancePay()), cause.name());
            assertEquals(0, BigDecimal.ZERO.compareTo(r.noticePay()), cause.name());
            assertEquals(0, r.vacationPay().add(BigDecimal.ZERO).compareTo(r.total()), cause.name());
        }
    }

    @Test
    void proportionalVacationFollowsDtExample() {
        // Ejemplo DT: 8 meses y 2 días → 10 + 0,0833 = 10,08 días hábiles.
        BigDecimal days = calc.proportionalVacationDays(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 9, 2));
        assertEquals(0, new BigDecimal("10.08").compareTo(days.setScale(2, java.math.RoundingMode.HALF_UP)));
    }

    @Test
    void businessDaysAreConvertedToCalendarDaysAddingWeekendsAndHolidays() {
        // Término lunes 30-11-2026. 10 días hábiles desde el martes 01-12: el 08-12 es feriado
        // (se pasa en la lista). Hábiles: 1,2,3,4,7,9,10,11,14,15 → termina el 15-12 = 15 días corridos.
        BigDecimal calendar = calc.toCalendarDays(BigDecimal.TEN, LocalDate.of(2026, 11, 30),
                Set.of(LocalDate.of(2026, 12, 8)));
        assertEquals(0, new BigDecimal("15").compareTo(calendar));
    }

    @Test
    void vacationPayIsDailySalaryTimesCalendarDays() {
        // Contrato desde 01-06-2026, término 30-11-2026 (lunes): 6 meses → 7,5 días hábiles.
        // Desde 01-12: hábiles 1,2,3,4,7,8,9 (7) → 9 días corridos + 0,5 = 9,5. 900.000/30 × 9,5 = 285.000
        SeveranceResult r = calc.calculate(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 11, 30),
                TerminationCause.RESIGNATION, true, new BigDecimal("900000"), UF, CAP, BigDecimal.ZERO, Set.of());
        assertEquals(0, new BigDecimal("7.50").compareTo(r.vacationBusinessDays()));
        assertEquals(0, new BigDecimal("9.50").compareTo(r.vacationCalendarDays()));
        assertEquals(0, new BigDecimal("285000").compareTo(r.vacationPay()));
    }

    @Test
    void invalidDatesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> run(LocalDate.of(2026, 5, 1), LocalDate.of(2026, 4, 1),
                TerminationCause.RESIGNATION, true, "1"));
    }
}
