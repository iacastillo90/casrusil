package com.casrusil.siierpai.modules.payroll.domain.service;

import com.casrusil.siierpai.modules.payroll.domain.model.ContractType;
import com.casrusil.siierpai.modules.payroll.domain.model.Employee;
import com.casrusil.siierpai.modules.payroll.domain.model.PayrollPeriod;
import com.casrusil.siierpai.modules.payroll.domain.model.Payslip;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

/**
 * Cálculo de una liquidación de sueldo mensual según la legislación chilena.
 *
 * <ol>
 * <li><b>Gratificación (art. 50 Código del Trabajo):</b> 25% de lo devengado en el mes, con
 * tope anual de 4,75 ingresos mínimos mensuales, pagado en doce partes (tope mensual =
 * 4,75 × IMM / 12).</li>
 * <li><b>Renta imponible:</b> sueldo base + gratificación. Las asignaciones no imponibles
 * (colación, movilización) no cotizan ni tributan.</li>
 * <li><b>Topes imponibles:</b> AFP, salud, SIS, mutual y reforma de pensiones cotizan hasta el tope
 * en UF del período; el Seguro de Cesantía tiene su propio tope (DL 3.500 art. 16, Ley 19.728).</li>
 * <li><b>AFP:</b> 10% más la comisión de la AFP del trabajador.</li>
 * <li><b>Salud:</b> Fonasa 7%. Isapre: el mayor entre el 7% y el plan pactado en UF; lo que excede
 * el 7% legal no rebaja la base del impuesto.</li>
 * <li><b>Seguro de Cesantía:</b> trabajador 0,6% solo con contrato indefinido; empleador 2,4%
 * (indefinido) o 3% (plazo fijo, obra o faena).</li>
 * <li><b>Impuesto Único de Segunda Categoría (art. 43 N°1 LIR):</b> tabla mensual en UTM sobre la
 * renta imponible menos las cotizaciones obligatorias del trabajador.</li>
 * <li><b>Costo empleador:</b> SIS, cotización adicional de la reforma de pensiones (Ley 21.735),
 * Seguro de Cesantía del empleador y mutual (Ley 16.744).</li>
 * </ol>
 *
 * <p>No hay valores legales escritos aquí: todos llegan en {@link PayrollParameters} y en el
 * período (UF, UTM e ingreso mínimo), para que el contador pueda ajustarlos cuando cambie la norma.
 */
public final class ChileanPayrollCalculator {

    private static final BigDecimal TWELVE = new BigDecimal("12");
    private static final BigDecimal WORKER_UNEMPLOYMENT_RATE = new BigDecimal("0.006");
    private static final BigDecimal EMPLOYER_UNEMPLOYMENT_INDEFINIDO = new BigDecimal("0.024");
    private static final BigDecimal EMPLOYER_UNEMPLOYMENT_PLAZO_FIJO = new BigDecimal("0.03");

    /**
     * Tramos mensuales del Impuesto Único en UTM: desde, hasta (null = sin tope), factor y
     * cantidad a rebajar en UTM.
     */
    private static final BigDecimal[][] IUSC_BRACKETS_UTM = {
            { bd("0"), bd("13.5"), bd("0"), bd("0") },
            { bd("13.5"), bd("30"), bd("0.04"), bd("0.54") },
            { bd("30"), bd("50"), bd("0.08"), bd("1.74") },
            { bd("50"), bd("70"), bd("0.135"), bd("4.49") },
            { bd("70"), bd("90"), bd("0.23"), bd("11.14") },
            { bd("90"), bd("120"), bd("0.304"), bd("17.8") },
            { bd("120"), bd("310"), bd("0.35"), bd("23.32") },
            { bd("310"), null, bd("0.4"), bd("38.82") },
    };

    private ChileanPayrollCalculator() {
    }

    public static Payslip calculate(Employee employee, PayrollPeriod period, PayrollParameters params) {
        requirePositive(employee.getBaseSalary(), "El sueldo base de " + employee.getFullName());
        requirePositive(period.getUfValue(), "El valor de la UF del período " + period.getPeriod());
        requirePositive(period.getUtmValue(), "El valor de la UTM del período " + period.getPeriod());
        requirePositive(period.getMinimumWage(), "El ingreso mínimo mensual del período " + period.getPeriod());

        BigDecimal uf = period.getUfValue();
        BigDecimal baseSalary = peso(employee.getBaseSalary());

        // 1. Gratificación art. 50 con tope mensual de 4,75 IMM / 12.
        BigDecimal gratificationCap = params.gratificationCapImm().multiply(period.getMinimumWage())
                .divide(TWELVE, 0, RoundingMode.HALF_UP);
        BigDecimal gratification = peso(baseSalary.multiply(params.gratificationRate())).min(gratificationCap);

        // 2. Renta imponible y topes.
        BigDecimal taxableIncome = baseSalary.add(gratification);
        BigDecimal pensionBase = taxableIncome.min(peso(params.pensionCapUf().multiply(uf)));
        BigDecimal unemploymentBase = taxableIncome.min(peso(params.unemploymentCapUf().multiply(uf)));
        BigDecimal nonTaxable = employee.getNonTaxableAllowance() != null
                ? peso(employee.getNonTaxableAllowance().max(BigDecimal.ZERO))
                : BigDecimal.ZERO;

        // 3. Cotizaciones del trabajador.
        BigDecimal afp = peso(pensionBase.multiply(params.afpRate(employee.getAfp())));
        BigDecimal legalHealth = peso(pensionBase.multiply(params.healthRate()));
        BigDecimal health = legalHealth;
        if (isIsapre(employee) && employee.getHealthPercentage() != null
                && employee.getHealthPercentage().signum() > 0) {
            // En Isapre el campo guarda el plan pactado en UF.
            health = legalHealth.max(peso(employee.getHealthPercentage().multiply(uf)));
        }
        ContractType contract = ContractType.parse(employee.getContractType());
        BigDecimal workerUnemployment = contract == ContractType.INDEFINIDO
                ? peso(unemploymentBase.multiply(WORKER_UNEMPLOYMENT_RATE))
                : BigDecimal.ZERO;

        // 4. Impuesto Único: la base rebaja solo las cotizaciones obligatorias (salud hasta el 7%).
        BigDecimal taxBase = taxableIncome.subtract(afp).subtract(legalHealth).subtract(workerUnemployment);
        BigDecimal singleTax = secondCategoryTax(taxBase, period.getUtmValue());

        BigDecimal totalDiscounts = afp.add(health).add(workerUnemployment).add(singleTax);
        BigDecimal netSalary = taxableIncome.add(nonTaxable).subtract(totalDiscounts);

        // 5. Aportes del empleador.
        BigDecimal employerSis = peso(pensionBase.multiply(params.sisRate()));
        BigDecimal employerPension = peso(pensionBase.multiply(params.employerPensionRate()));
        BigDecimal employerUnemployment = peso(unemploymentBase.multiply(contract == ContractType.INDEFINIDO
                ? EMPLOYER_UNEMPLOYMENT_INDEFINIDO
                : EMPLOYER_UNEMPLOYMENT_PLAZO_FIJO));
        BigDecimal employerMutual = peso(pensionBase.multiply(params.mutualRate()));
        BigDecimal employerContributions = employerSis.add(employerPension).add(employerUnemployment)
                .add(employerMutual);

        return Payslip.builder()
                .companyId(employee.getCompanyId())
                .employeeId(employeeUuid(employee.getId()))
                .employeeRef(employee.getId())
                .periodId(period.getId())
                .baseSalary(baseSalary)
                .gratification(gratification)
                .taxableIncome(taxableIncome)
                .nonTaxableIncome(nonTaxable)
                .pensionTaxableBase(pensionBase)
                .unemploymentTaxableBase(unemploymentBase)
                .afpDiscount(afp)
                .healthDiscount(health)
                .unemploymentInsurance(workerUnemployment)
                .singleTax(singleTax)
                .totalDiscounts(totalDiscounts)
                .netSalary(netSalary)
                .employerSis(employerSis)
                .employerPension(employerPension)
                .employerUnemployment(employerUnemployment)
                .employerMutual(employerMutual)
                .employerCost(taxableIncome.add(nonTaxable).add(employerContributions))
                .build();
    }

    /** Impuesto Único mensual; nunca negativo. */
    public static BigDecimal secondCategoryTax(BigDecimal taxBase, BigDecimal utm) {
        if (taxBase == null || utm == null || taxBase.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        for (BigDecimal[] bracket : IUSC_BRACKETS_UTM) {
            BigDecimal lower = bracket[0].multiply(utm);
            BigDecimal upper = bracket[1] != null ? bracket[1].multiply(utm) : null;
            if (taxBase.compareTo(lower) > 0 && (upper == null || taxBase.compareTo(upper) <= 0)) {
                BigDecimal tax = taxBase.multiply(bracket[2]).subtract(bracket[3].multiply(utm));
                return peso(tax.max(BigDecimal.ZERO));
            }
        }
        return BigDecimal.ZERO;
    }

    /** Identificador estable de la liquidación a partir del id numérico del trabajador. */
    public static UUID employeeUuid(Long employeeId) {
        return UUID.nameUUIDFromBytes(String.valueOf(employeeId).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static boolean isIsapre(Employee employee) {
        return employee.getHealthSystem() != null
                && employee.getHealthSystem().toUpperCase().contains("ISAPRE");
    }

    private static void requirePositive(BigDecimal value, String what) {
        if (value == null || value.signum() <= 0) {
            throw new IllegalArgumentException(what + " debe estar configurado y ser mayor que cero.");
        }
    }

    private static BigDecimal peso(BigDecimal value) {
        return value.setScale(0, RoundingMode.HALF_UP);
    }

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }
}
