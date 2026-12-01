package com.casrusil.siierpai.modules.payroll.domain.service;

import com.casrusil.siierpai.modules.integration_chile_data.domain.exception.LegalParameterMissingException;
import com.casrusil.siierpai.modules.payroll.domain.model.Employee;
import com.casrusil.siierpai.modules.payroll.domain.model.PayrollLegalRates;
import com.casrusil.siierpai.modules.payroll.domain.model.PayrollPeriod;
import com.casrusil.siierpai.modules.payroll.domain.model.PayrollVariables;
import com.casrusil.siierpai.modules.payroll.domain.model.Payslip;
import com.casrusil.siierpai.modules.payroll.support.InMemoryLegalParameters;
import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Liquidación de sueldo con los valores legales de noviembre 2026 (UF 30-11-2026
 * $41.439,89 y UTM $72.440, Previred nov-2026). La liquidación de ejemplo coincide
 * con el cálculo manual escrito en el informe de A4.
 */
class PayslipCalculatorTest {

    private static final BigDecimal UF = new BigDecimal("41439.89");
    private static final BigDecimal UTM = new BigDecimal("72440");

    private final PayslipCalculator calculator = new PayslipCalculator();
    private final InMemoryLegalParameters params = new InMemoryLegalParameters();

    private PayrollLegalRates rates() {
        return PayrollLegalRates.load(params, LocalDate.of(2026, 11, 1));
    }

    private static PayrollPeriod nov2026() {
        return PayrollPeriod.builder().id(1L).companyId("c").period(YearMonth.of(2026, 11))
                .ufValue(UF).utmValue(UTM).build();
    }

    private static Employee.EmployeeBuilder base(String salary) {
        return Employee.builder().id(1L).companyId("c").rut("12345678-5").fullName("Pérez Soto Ana")
                .baseSalary(new BigDecimal(salary)).afp("Habitat").healthSystem("Fonasa")
                .contractType("INDEFINIDO").hireDate(LocalDate.of(2022, 3, 1)).familyLoads(0);
    }

    private Payslip calc(Employee e, PayrollVariables v) {
        return calculator.calculate(e, nov2026(), v, rates());
    }

    private static void eq(long expected, BigDecimal actual, String what) {
        assertEquals(0, BigDecimal.valueOf(expected).compareTo(actual), what + ": esperado " + expected + ", obtenido " + actual);
    }

    /** Liquidación de ejemplo: ver "Cálculo manual" en el informe. */
    @Test
    void exampleLiquidationMatchesManualCalculation() {
        Employee e = base("1400000").mealAllowance(new BigDecimal("50000"))
                .transportAllowance(new BigDecimal("40000")).build();
        Payslip p = calc(e, new PayrollVariables(1L, 30, new BigDecimal("5"), null));

        eq(1_400_000, p.getBaseSalary(), "sueldo");
        eq(58_333, p.getOvertimePay(), "horas extra");
        eq(219_115, p.getGratification(), "gratificación con tope");
        eq(1_677_448, p.getTaxableIncome(), "total imponible");
        eq(189_048, p.getAfpDiscount(), "AFP Habitat 11,27%");
        eq(117_421, p.getHealthDiscount(), "salud 7%");
        eq(10_065, p.getUnemploymentInsurance(), "AFC trabajador 0,6%");
        eq(1_360_914, p.getTaxBase(), "base tributable");
        eq(15_319, p.getSingleTax(), "impuesto único tramo 2");
        eq(0, p.getFamilyAllowance(), "asignación familiar (tramo D)");
        eq(90_000, p.getNonTaxableIncome(), "no imponibles");
        eq(331_853, p.getTotalDiscounts(), "total descuentos");
        eq(1_435_595, p.getNetSalary(), "líquido");
        eq(30_026, p.getEmployerSis(), "SIS empleador 1,79%");
        eq(40_259, p.getEmployerAfc(), "AFC empleador 2,4%");
        eq(1_677, p.getEmployerAfpIndividual(), "aporte empleador cuenta individual 0,1%");
        eq(11_910, p.getEmployerLifeExpectancy(), "expectativa de vida 0,71%");
        eq(3_187, p.getEmployerProtectedReturn(), "rentabilidad protegida 0,19%");
    }

    @Test
    void salaryIsProportionalToWorkedDays() {
        Payslip p = calc(base("900000").build(), new PayrollVariables(1L, 15, null, null));
        eq(450_000, p.getBaseSalary(), "medio mes");
        assertEquals(15, p.getWorkedDays());
    }

    @Test
    void overtimeUsesAgreedWeeklyHoursWhenPresent() {
        // 1.200.000 / 30 × 28 / (4 × 40) = 7.000 la hora; × 1,5 = 10.500; × 10 h = 105.000
        Payslip p = calc(base("1200000").weeklyHours(40).build(), new PayrollVariables(1L, 30, BigDecimal.TEN, null));
        eq(105_000, p.getOvertimePay(), "horas extra jornada 40 h");
    }

    @Test
    void overtimeFallsBackToLegalMaximumWeeklyHours() {
        // 1.260.000 / 30 × 28 / (4 × 42) = 7.000; × 1,5 × 2 h = 21.000
        Payslip p = calc(base("1260000").build(), new PayrollVariables(1L, 30, new BigDecimal("2"), null));
        eq(21_000, p.getOvertimePay(), "horas extra jornada legal 42 h");
    }

    @Test
    void gratificationIs25PercentBelowTheCap() {
        Payslip p = calc(base("600000").build(), PayrollVariables.none(1L));
        eq(150_000, p.getGratification(), "25% de 600.000");
    }

    @Test
    void gratificationIsCappedAt475MinimumWagesPerYear() {
        // 4,75 × 553.553 / 12 = 219.114,73 → 219.115
        Payslip p = calc(base("2000000").build(), PayrollVariables.none(1L));
        eq(219_115, p.getGratification(), "tope gratificación");
    }

    @Test
    void afpAndHealthUse90UfCapAndAfcUses1352UfCap() {
        Payslip p = calc(base("6000000").build(), PayrollVariables.none(1L));
        eq(6_219_115, p.getTaxableIncome(), "imponible");
        eq(3_729_590, p.getAfpTaxableBase(), "tope AFP 90 UF");
        eq(5_602_673, p.getAfcTaxableBase(), "tope AFC 135,2 UF");
        eq(420_325, p.getAfpDiscount(), "AFP sobre tope");
        eq(261_071, p.getHealthDiscount(), "salud sobre tope");
        eq(33_616, p.getUnemploymentInsurance(), "AFC sobre tope");
    }

    @Test
    void isaprePlanAboveSevenPercentIsDiscountedButOnlySevenPercentReducesTax() {
        // 856.250 + 25% (214.063) = 1.070.313; 7% = 74.922; plan 5 UF = 207.199
        Payslip p = calc(base("856250").healthSystem("Isapre Colmena").isaprePlanUf(new BigDecimal("5")).build(),
                PayrollVariables.none(1L));
        eq(1_070_313, p.getTaxableIncome(), "imponible");
        eq(74_922, p.getHealthLegalDiscount(), "7% legal");
        eq(207_199, p.getHealthDiscount(), "plan Isapre 5 UF");
        BigDecimal expectedBase = p.getTaxableIncome().subtract(p.getAfpDiscount()).subtract(p.getHealthLegalDiscount())
                .subtract(p.getUnemploymentInsurance());
        assertEquals(0, expectedBase.compareTo(p.getTaxBase()), "solo el 7% rebaja la base tributable");
    }

    @Test
    void fixedTermContractHasNoWorkerAfcAndEmployerPays3Percent() {
        Payslip p = calc(base("800000").contractType("PLAZO_FIJO").build(), PayrollVariables.none(1L));
        eq(0, p.getUnemploymentInsurance(), "AFC trabajador plazo fijo");
        eq(30_000, p.getEmployerAfc(), "AFC empleador 3% de 1.000.000");
    }

    @Test
    void after11YearsWorkerStopsAfcAndEmployerPays08Percent() {
        Payslip p = calc(base("800000").hireDate(LocalDate.of(2014, 1, 1)).build(), PayrollVariables.none(1L));
        eq(0, p.getUnemploymentInsurance(), "AFC trabajador con 11 años");
        eq(8_000, p.getEmployerAfc(), "AFC empleador 0,8%");
    }

    @Test
    void incomeBelow135UtmIsExempt() {
        Payslip p = calc(base("700000").build(), PayrollVariables.none(1L));
        eq(0, p.getSingleTax(), "exento");
    }

    @Test
    void highIncomeUsesUpperBracket() {
        // Base tributable 4.000.000 → tramo 4 (50–70 UTM): 4.000.000 × 0,135 − 4,49 × 72.440 = 214.744,4
        assertEquals(0, new BigDecimal("214744").compareTo(
                calculator.secondCategoryTax(new BigDecimal("4000000"), UTM, rates())));
    }

    @Test
    void familyAllowanceUsesBracketTimesLoads() {
        // 480.000 + 25% = 600.000 ≤ 649.039 → tramo A: 2 × 22.601
        Payslip p = calc(base("480000").familyLoads(2).build(), PayrollVariables.none(1L));
        assertEquals("A", p.getFamilyAllowanceBracket());
        eq(45_202, p.getFamilyAllowance(), "asignación familiar");
    }

    @Test
    void unknownAfpRateIsA422NotAnInventedRate() {
        assertThrows(LegalParameterMissingException.class,
                () -> calc(base("800000").afp("AFP Inexistente").build(), PayrollVariables.none(1L)));
    }

    @Test
    void periodWithoutLoadedParametersIsA422() {
        assertThrows(LegalParameterMissingException.class,
                () -> PayrollLegalRates.load(params, LocalDate.of(2026, 8, 1)));
    }

    @Test
    void unsupportedContractTypeIsRejected() {
        assertThrows(UnprocessableEntityException.class,
                () -> calc(base("800000").contractType("HONORARIOS").build(), PayrollVariables.none(1L)));
    }
}
