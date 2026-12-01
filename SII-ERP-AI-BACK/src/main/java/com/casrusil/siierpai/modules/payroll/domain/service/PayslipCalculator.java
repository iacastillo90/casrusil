package com.casrusil.siierpai.modules.payroll.domain.service;

import com.casrusil.siierpai.modules.integration_chile_data.domain.model.IncomeTaxBracket;
import com.casrusil.siierpai.modules.payroll.domain.model.Employee;
import com.casrusil.siierpai.modules.payroll.domain.model.PayrollLegalRates;
import com.casrusil.siierpai.modules.payroll.domain.model.PayrollPeriod;
import com.casrusil.siierpai.modules.payroll.domain.model.PayrollVariables;
import com.casrusil.siierpai.modules.payroll.domain.model.Payslip;
import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Period;
import java.util.Locale;

/**
 * Cálculo legal de una liquidación de sueldo (Chile). Sin estado y sin valores
 * fijos: todas las tasas y topes vienen de {@link PayrollLegalRates}.
 *
 * <p>Reglas (cada una con su test en {@code PayslipCalculatorTest}):</p>
 * <ol>
 *   <li>Sueldo proporcional a días trabajados (base 30).</li>
 *   <li>Horas extra (art. 32 CT): valor hora = sueldo / 30 × 28 / (4 × jornada semanal),
 *       con recargo legal; jornada = la pactada o la máxima legal vigente.</li>
 *   <li>Gratificación (art. 50 CT): tasa sobre lo devengado, con tope anual en IMM / 12.</li>
 *   <li>Topes imponibles en UF: AFP y salud con el tope AFP; AFC con su propio tope.</li>
 *   <li>AFP por administradora; salud 7 % o plan Isapre en UF si es mayor (solo el 7 %
 *       rebaja el impuesto).</li>
 *   <li>AFC según contrato y antigüedad (11 años).</li>
 *   <li>Impuesto único por tramos en UTM.</li>
 *   <li>Asignación familiar por tramo × cargas; colación y movilización no imponibles.</li>
 *   <li>Aportes del empleador: AFC, SIS, cuenta individual y Seguro Social (Ley 21.735).</li>
 * </ol>
 * Todos los montos se redondean al peso (HALF_UP) en cada concepto.
 */
public final class PayslipCalculator {

    private static final BigDecimal THIRTY = BigDecimal.valueOf(30);
    private static final MathContext MC = MathContext.DECIMAL64;

    public Payslip calculate(Employee employee, PayrollPeriod period, PayrollVariables variables, PayrollLegalRates rates) {
        if (employee.getBaseSalary() == null) {
            throw new UnprocessableEntityException("El trabajador " + employee.getRut() + " no tiene sueldo base");
        }
        if (period.getUfValue() == null || period.getUtmValue() == null) {
            throw new UnprocessableEntityException("El período no tiene UF/UTM");
        }
        int workedDays = variables.workedDays() == null ? 30 : variables.workedDays();
        if (workedDays < 0 || workedDays > 30) {
            throw new IllegalArgumentException("Días trabajados fuera de rango (0–30): " + workedDays);
        }

        BigDecimal monthlySalary = employee.getBaseSalary();
        BigDecimal baseSalary = peso(monthlySalary.multiply(BigDecimal.valueOf(workedDays)).divide(THIRTY, MC));
        BigDecimal overtimeHours = nz(variables.overtimeHours());
        BigDecimal overtimePay = overtimePay(employee, monthlySalary, overtimeHours, rates);
        BigDecimal otherTaxable = peso(nz(variables.otherTaxableIncome()));

        BigDecimal gratification = gratification(baseSalary.add(overtimePay).add(otherTaxable), rates);
        BigDecimal taxableIncome = baseSalary.add(overtimePay).add(otherTaxable).add(gratification);

        BigDecimal uf = period.getUfValue();
        BigDecimal afpBase = taxableIncome.min(peso(rates.taxableCapAfpUf().multiply(uf)));
        BigDecimal afcBase = taxableIncome.min(peso(rates.taxableCapAfcUf().multiply(uf)));

        BigDecimal afpRate = rates.afpWorkerRate().apply(employee.getAfp());
        BigDecimal afpDiscount = peso(afpBase.multiply(afpRate));

        BigDecimal healthLegal = peso(afpBase.multiply(rates.healthRate()));
        BigDecimal healthDiscount = healthLegal;
        BigDecimal planUf = isaprePlanUf(employee);
        if (isIsapre(employee) && planUf != null) {
            healthDiscount = healthLegal.max(peso(planUf.multiply(uf)));
        }

        String contract = contractType(employee);
        boolean elevenYears = seniorityYears(employee, period) >= 11;
        BigDecimal afcWorkerRate = "INDEFINIDO".equals(contract) && !elevenYears
                ? rates.afcWorkerRateIndefinite() : BigDecimal.ZERO;
        BigDecimal afcEmployerRate = switch (contract) {
            case "PLAZO_FIJO" -> rates.afcEmployerRateFixedTerm();
            case "CASA_PARTICULAR" -> rates.afcEmployerRateHousehold();
            default -> elevenYears ? rates.afcEmployerRateIndefinite11y() : rates.afcEmployerRateIndefinite();
        };
        BigDecimal afcDiscount = peso(afcBase.multiply(afcWorkerRate));

        BigDecimal taxBase = taxableIncome.subtract(afpDiscount).subtract(healthLegal).subtract(afcDiscount).max(BigDecimal.ZERO);
        BigDecimal singleTax = secondCategoryTax(taxBase, period.getUtmValue(), rates);

        int loads = employee.getFamilyLoads() == null ? 0 : employee.getFamilyLoads();
        String bracket = familyAllowanceBracket(taxableIncome, rates);
        BigDecimal familyAllowance = familyAllowancePerLoad(bracket, rates).multiply(BigDecimal.valueOf(loads));
        BigDecimal meal = peso(nz(employee.getMealAllowance()));
        BigDecimal transport = peso(nz(employee.getTransportAllowance()));
        BigDecimal nonTaxable = meal.add(transport).add(familyAllowance);

        BigDecimal totalDiscounts = afpDiscount.add(healthDiscount).add(afcDiscount).add(singleTax);
        BigDecimal netSalary = taxableIncome.add(nonTaxable).subtract(totalDiscounts);

        return Payslip.builder()
                .companyId(employee.getCompanyId())
                .periodId(period.getId())
                .workedDays(workedDays)
                .baseSalary(baseSalary)
                .overtimeHours(overtimeHours)
                .overtimePay(overtimePay)
                .otherTaxableIncome(otherTaxable)
                .gratification(gratification)
                .taxableIncome(taxableIncome)
                .mealAllowance(meal)
                .transportAllowance(transport)
                .familyAllowance(familyAllowance)
                .familyAllowanceBracket(bracket)
                .nonTaxableIncome(nonTaxable)
                .afpTaxableBase(afpBase)
                .afcTaxableBase(afcBase)
                .afpDiscount(afpDiscount)
                .healthLegalDiscount(healthLegal)
                .healthDiscount(healthDiscount)
                .unemploymentInsurance(afcDiscount)
                .taxBase(taxBase)
                .singleTax(singleTax)
                .totalDiscounts(totalDiscounts)
                .netSalary(netSalary)
                .employerAfc(peso(afcBase.multiply(afcEmployerRate)))
                .employerSis(peso(afpBase.multiply(rates.sisEmployerRate())))
                .employerAfpIndividual(peso(afpBase.multiply(rates.afpEmployerIndividualRate())))
                .employerLifeExpectancy(peso(afpBase.multiply(rates.lifeExpectancyEmployerRate())))
                .employerProtectedReturn(peso(afpBase.multiply(rates.protectedReturnEmployerRate())))
                .build();
    }

    /** Horas extra: sueldo / 30 × 28 / (4 × jornada) × (1 + recargo) × horas. */
    BigDecimal overtimePay(Employee employee, BigDecimal monthlySalary, BigDecimal hours, PayrollLegalRates rates) {
        if (hours.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal weeklyHours = employee.getWeeklyHours() != null && employee.getWeeklyHours() > 0
                ? BigDecimal.valueOf(employee.getWeeklyHours()) : rates.weeklyHoursMax();
        BigDecimal hourValue = monthlySalary.divide(THIRTY, MC).multiply(BigDecimal.valueOf(28))
                .divide(weeklyHours.multiply(BigDecimal.valueOf(4)), MC);
        return peso(hourValue.multiply(BigDecimal.ONE.add(rates.overtimeSurcharge())).multiply(hours));
    }

    /** Gratificación del art. 50 con tope mensual = IMM × tope anual / 12. */
    BigDecimal gratification(BigDecimal accrued, PayrollLegalRates rates) {
        BigDecimal byRate = peso(accrued.multiply(rates.gratificationRate()));
        BigDecimal monthlyCap = peso(rates.minimumWage().multiply(rates.gratificationCapImmYear()).divide(BigDecimal.valueOf(12), MC));
        return byRate.min(monthlyCap);
    }

    /** Impuesto único: base × factor − rebaja (UTM), según el tramo de la base. */
    BigDecimal secondCategoryTax(BigDecimal taxBase, BigDecimal utm, PayrollLegalRates rates) {
        if (taxBase.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        for (IncomeTaxBracket b : rates.incomeTaxBrackets()) {
            BigDecimal lower = b.lowerUtm().multiply(utm);
            BigDecimal upper = b.upperUtm() == null ? null : b.upperUtm().multiply(utm);
            if (taxBase.compareTo(lower) > 0 && (upper == null || taxBase.compareTo(upper) <= 0)) {
                return peso(taxBase.multiply(b.factor()).subtract(b.rebateUtm().multiply(utm)).max(BigDecimal.ZERO));
            }
        }
        return BigDecimal.ZERO;
    }

    /** Tramo de asignación familiar por renta (A, B, C o D sin derecho). */
    String familyAllowanceBracket(BigDecimal income, PayrollLegalRates rates) {
        if (income.compareTo(rates.familyAllowanceALimit()) <= 0) return "A";
        if (income.compareTo(rates.familyAllowanceBLimit()) <= 0) return "B";
        if (income.compareTo(rates.familyAllowanceCLimit()) <= 0) return "C";
        return "D";
    }

    private BigDecimal familyAllowancePerLoad(String bracket, PayrollLegalRates rates) {
        return switch (bracket) {
            case "A" -> rates.familyAllowanceAAmount();
            case "B" -> rates.familyAllowanceBAmount();
            case "C" -> rates.familyAllowanceCAmount();
            default -> BigDecimal.ZERO;
        };
    }

    static String contractType(Employee employee) {
        String c = employee.getContractType();
        if (c == null || c.isBlank()) {
            return "INDEFINIDO";
        }
        String n = c.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
        return switch (n) {
            case "INDEFINIDO", "PLAZO_FIJO", "CASA_PARTICULAR" -> n;
            default -> throw new UnprocessableEntityException("Tipo de contrato no soportado: " + c
                    + " (INDEFINIDO, PLAZO_FIJO o CASA_PARTICULAR)");
        };
    }

    static int seniorityYears(Employee employee, PayrollPeriod period) {
        if (employee.getHireDate() == null) {
            return 0;
        }
        LocalDate end = period.getPeriod().atEndOfMonth();
        return Math.max(0, Period.between(employee.getHireDate(), end).getYears());
    }

    static boolean isIsapre(Employee employee) {
        return employee.getHealthSystem() != null
                && !employee.getHealthSystem().toUpperCase(Locale.ROOT).contains("FONASA");
    }

    /** Plan Isapre en UF; por compatibilidad, {@code healthPercentage} se leía como UF pactadas. */
    static BigDecimal isaprePlanUf(Employee employee) {
        return employee.getIsaprePlanUf() != null ? employee.getIsaprePlanUf() : employee.getHealthPercentage();
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    static BigDecimal peso(BigDecimal v) {
        return v.setScale(0, RoundingMode.HALF_UP);
    }
}
