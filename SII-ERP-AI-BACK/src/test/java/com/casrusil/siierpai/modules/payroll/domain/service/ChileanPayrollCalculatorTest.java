package com.casrusil.siierpai.modules.payroll.domain.service;

import com.casrusil.siierpai.modules.payroll.domain.model.Employee;
import com.casrusil.siierpai.modules.payroll.domain.model.PayrollPeriod;
import com.casrusil.siierpai.modules.payroll.domain.model.Payslip;
import com.casrusil.siierpai.modules.payroll.infrastructure.config.PayrollParametersProvider;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Casos calculados a mano con los indicadores de diciembre 2026: UF $41.439,89 (30-11-2026),
 * UTM $72.802, ingreso mínimo $553.553, AFP Habitat 11,27%.
 */
class ChileanPayrollCalculatorTest {

    private final PayrollParameters params = new PayrollParametersProvider().current();

    private final PayrollPeriod december = PayrollPeriod.builder()
            .id(1L).companyId("c1").period(YearMonth.of(2026, 12))
            .ufValue(new BigDecimal("41439.89")).utmValue(new BigDecimal("72802"))
            .minimumWage(new BigDecimal("553553")).build();

    private Employee.EmployeeBuilder employee(String baseSalary) {
        return Employee.builder().id(7L).companyId("c1").rut("12345678-5").fullName("Ana Pérez")
                .baseSalary(new BigDecimal(baseSalary)).afp("Habitat").healthSystem("FONASA")
                .contractType("INDEFINIDO");
    }

    @Test
    void sueldoDeUnMillonConFonasaEIndefinido() {
        Payslip p = ChileanPayrollCalculator.calculate(employee("1000000").build(), december, params);

        // Gratificación: 25% = 250.000, pero el tope mensual es 4,75 × 553.553 / 12 = 219.115.
        assertThat(p.getGratification()).isEqualByComparingTo("219115");
        assertThat(p.getTaxableIncome()).isEqualByComparingTo("1219115");
        assertThat(p.getAfpDiscount()).isEqualByComparingTo("137394");
        assertThat(p.getHealthDiscount()).isEqualByComparingTo("85338");
        assertThat(p.getUnemploymentInsurance()).isEqualByComparingTo("7315");
        // Base del impuesto 989.068: segundo tramo (4% menos 0,54 UTM).
        assertThat(p.getSingleTax()).isEqualByComparingTo("250");
        assertThat(p.getTotalDiscounts()).isEqualByComparingTo("230297");
        assertThat(p.getNetSalary()).isEqualByComparingTo("988818");

        assertThat(p.getEmployerSis()).isEqualByComparingTo("21822");
        assertThat(p.getEmployerPension()).isEqualByComparingTo("20847");
        assertThat(p.getEmployerUnemployment()).isEqualByComparingTo("29259");
        assertThat(p.getEmployerMutual()).isEqualByComparingTo("11338");
        assertThat(p.getEmployerCost()).isEqualByComparingTo("1302381");
        assertThat(p.getEmployeeRef()).isEqualTo(7L);
    }

    @Test
    void lasCotizacionesSeTopanEnUf() {
        Payslip p = ChileanPayrollCalculator.calculate(employee("5000000").build(), december, params);

        assertThat(p.getTaxableIncome()).isEqualByComparingTo("5219115");
        // 90 UF para AFP y salud; el seguro de cesantía (135,2 UF) no alcanza a toparse.
        assertThat(p.getPensionTaxableBase()).isEqualByComparingTo("3729590");
        assertThat(p.getUnemploymentTaxableBase()).isEqualByComparingTo("5219115");
        assertThat(p.getAfpDiscount()).isEqualByComparingTo("420325");
        assertThat(p.getHealthDiscount()).isEqualByComparingTo("261071");
    }

    @Test
    void isapreCobraElPlanPactadoPeroElImpuestoSoloRebajaElSietePorCiento() {
        Payslip fonasa = ChileanPayrollCalculator.calculate(employee("1000000").build(), december, params);
        Payslip isapre = ChileanPayrollCalculator.calculate(employee("1000000")
                .healthSystem("ISAPRE").healthPercentage(new BigDecimal("5")).build(), december, params);

        assertThat(isapre.getHealthDiscount()).isEqualByComparingTo("207199");
        assertThat(isapre.getSingleTax()).isEqualByComparingTo(fonasa.getSingleTax());
    }

    @Test
    void plazoFijoNoDescuentaCesantiaAlTrabajadorYElEmpleadorPagaTresPorCiento() {
        Payslip p = ChileanPayrollCalculator.calculate(employee("1000000").contractType("PLAZO_FIJO").build(),
                december, params);

        assertThat(p.getUnemploymentInsurance()).isEqualByComparingTo("0");
        assertThat(p.getEmployerUnemployment()).isEqualByComparingTo("36573");
    }

    @Test
    void lasAsignacionesNoImponiblesSumanAlLiquidoSinCotizar() {
        Payslip base = ChileanPayrollCalculator.calculate(employee("1000000").build(), december, params);
        Payslip conColacion = ChileanPayrollCalculator.calculate(employee("1000000")
                .nonTaxableAllowance(new BigDecimal("60000")).build(), december, params);

        assertThat(conColacion.getAfpDiscount()).isEqualByComparingTo(base.getAfpDiscount());
        assertThat(conColacion.getNetSalary()).isEqualByComparingTo(base.getNetSalary().add(new BigDecimal("60000")));
    }

    @Test
    void impuestoUnicoPorTramos() {
        BigDecimal utm = new BigDecimal("72802");
        assertThat(ChileanPayrollCalculator.secondCategoryTax(new BigDecimal("900000"), utm)).isEqualByComparingTo("0");
        // 3.000.000: tramo 8% (30–50 UTM) → 240.000 − 1,74 × 72.802 = 113.325.
        assertThat(ChileanPayrollCalculator.secondCategoryTax(new BigDecimal("3000000"), utm))
                .isEqualByComparingTo("113325");
        // 30.000.000: tramo 40% → 12.000.000 − 38,82 × 72.802 = 9.173.826.
        assertThat(ChileanPayrollCalculator.secondCategoryTax(new BigDecimal("30000000"), utm))
                .isEqualByComparingTo("9173826");
    }

    @Test
    void sinIndicadoresDelMesNoCalcula() {
        PayrollPeriod sinUf = PayrollPeriod.builder().period(YearMonth.of(2026, 12))
                .utmValue(new BigDecimal("72802")).minimumWage(new BigDecimal("553553")).build();
        assertThatThrownBy(() -> ChileanPayrollCalculator.calculate(employee("1000000").build(), sinUf, params))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("UF");
    }
}
