package com.casrusil.siierpai.modules.integration_chile_data;

import com.casrusil.siierpai.modules.integration_chile_data.domain.exception.LegalParameterMissingException;
import com.casrusil.siierpai.modules.integration_chile_data.domain.model.IncomeTaxBracket;
import com.casrusil.siierpai.modules.integration_chile_data.domain.model.LegalParameterCode;
import com.casrusil.siierpai.modules.integration_chile_data.domain.port.out.LegalParameterProvider;
import com.casrusil.siierpai.modules.payroll.application.service.PayrollUseCase;
import com.casrusil.siierpai.modules.payroll.domain.dto.OpenPayrollPeriodRequest;
import com.casrusil.siierpai.modules.payroll.domain.dto.PayrollProcessRequest;
import com.casrusil.siierpai.modules.payroll.domain.dto.PayslipResponse;
import com.casrusil.siierpai.modules.payroll.domain.model.Employee;
import com.casrusil.siierpai.modules.payroll.domain.model.PayrollVariables;
import com.casrusil.siierpai.modules.payroll.domain.port.EmployeeRepositoryPort;
import com.casrusil.siierpai.modules.payroll.domain.port.PayslipRepositoryPort;
import com.casrusil.siierpai.modules.payroll.domain.model.Payslip;
import com.casrusil.siierpai.shared.test.BaseIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Parámetros legales sembrados por la migración, leídos con el adaptador JPA real,
 * y la liquidación de ejemplo calculada y guardada contra PostgreSQL.
 */
class LegalParametersIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private LegalParameterProvider legalParameters;
    @Autowired
    private PayrollUseCase payroll;
    @Autowired
    private EmployeeRepositoryPort employees;
    @Autowired
    private PayslipRepositoryPort payslips;

    @Test
    void seededValuesAreReadByValidity() {
        LocalDate nov = LocalDate.of(2026, 11, 15);
        assertEquals(0, new BigDecimal("0.1127").compareTo(
                legalParameters.require(LegalParameterCode.afpWorkerRate("AFP Habitat"), nov)));
        assertEquals(0, new BigDecimal("0.1116").compareTo(
                legalParameters.require(LegalParameterCode.afpWorkerRate("Plan Vital"), nov)));
        assertEquals(0, new BigDecimal("553553").compareTo(
                legalParameters.require(LegalParameterCode.MINIMUM_WAGE, nov)));
        // Jornada: 44 h antes del 26-04-2026, 42 h desde esa fecha.
        assertEquals(0, new BigDecimal("44").compareTo(
                legalParameters.require(LegalParameterCode.WEEKLY_HOURS_MAX, LocalDate.of(2026, 4, 25))));
        assertEquals(0, new BigDecimal("42").compareTo(
                legalParameters.require(LegalParameterCode.WEEKLY_HOURS_MAX, LocalDate.of(2026, 4, 26))));
        // Honorarios por año (F05) e IDPC por régimen (F04).
        assertEquals(0, new BigDecimal("0.1525").compareTo(
                legalParameters.require(LegalParameterCode.FEES_RETENTION_RATE, LocalDate.of(2026, 6, 1))));
        assertEquals(0, new BigDecimal("0.16").compareTo(
                legalParameters.require(LegalParameterCode.FEES_RETENTION_RATE, LocalDate.of(2027, 6, 1))));
        assertEquals(0, new BigDecimal("0.125").compareTo(
                legalParameters.require(LegalParameterCode.IDPC_RATE_PROPYME, LocalDate.of(2026, 6, 1))));
        assertEquals(0, new BigDecimal("0.27").compareTo(
                legalParameters.require(LegalParameterCode.IDPC_RATE_GENERAL, LocalDate.of(2026, 6, 1))));

        // Valores que cambian durante 2026 (Previred ene a nov).
        assertEquals(0, new BigDecimal("89.9").compareTo(
                legalParameters.require(LegalParameterCode.TAXABLE_CAP_AFP_UF, LocalDate.of(2026, 1, 1))));
        assertEquals(0, new BigDecimal("90").compareTo(
                legalParameters.require(LegalParameterCode.TAXABLE_CAP_AFP_UF, LocalDate.of(2026, 2, 1))));
        assertEquals(0, new BigDecimal("0.0154").compareTo(
                legalParameters.require(LegalParameterCode.SIS_EMPLOYER_RATE, LocalDate.of(2026, 3, 1))));
        assertEquals(0, new BigDecimal("0.0200").compareTo(
                legalParameters.require(LegalParameterCode.SIS_EMPLOYER_RATE, LocalDate.of(2026, 7, 1))));
        assertEquals(0, new BigDecimal("0.0178").compareTo(
                legalParameters.require(LegalParameterCode.SIS_EMPLOYER_RATE, LocalDate.of(2026, 10, 1))));
        assertEquals(0, new BigDecimal("539000").compareTo(
                legalParameters.require(LegalParameterCode.MINIMUM_WAGE, LocalDate.of(2026, 4, 1))));
        assertEquals(0, new BigDecimal("22007").compareTo(
                legalParameters.require(LegalParameterCode.FAMILY_ALLOWANCE_A_AMOUNT, LocalDate.of(2026, 5, 1))));
        assertEquals(0, new BigDecimal("22601").compareTo(
                legalParameters.require(LegalParameterCode.FAMILY_ALLOWANCE_A_AMOUNT, LocalDate.of(2026, 6, 1))));

        List<IncomeTaxBracket> brackets = legalParameters.incomeTaxBrackets(nov);
        assertEquals(8, brackets.size());
        assertEquals(0, new BigDecimal("13.5").compareTo(brackets.get(0).upperUtm()));
        assertEquals(null, brackets.get(7).upperUtm());
    }

    @Test
    void idpcAndFeeRatesFromV14() {
        // V14: Pro Pyme 10% en 2020-2023 y retención 2024/2025 (años que el código fijo ya cubría).
        assertEquals(0, new BigDecimal("0.10").compareTo(
                legalParameters.require(LegalParameterCode.IDPC_RATE_PROPYME, LocalDate.of(2023, 1, 1))));
        assertEquals(0, new BigDecimal("0.15").compareTo(
                legalParameters.require(LegalParameterCode.IDPC_RATE_PROPYME, LocalDate.of(2028, 1, 1))));
        // valid_to: la tasa Pro Pyme de 2028 no se extiende a 2029 sin fuente.
        assertTrue(legalParameters.find(LegalParameterCode.IDPC_RATE_PROPYME, LocalDate.of(2029, 1, 1)).isEmpty());
        // Antes de la primera tasa cargada: sin valor (422).
        assertTrue(legalParameters.find(LegalParameterCode.IDPC_RATE_GENERAL, LocalDate.of(2019, 1, 1)).isEmpty());
    }

    /** Retención de honorarios: un caso por año cargado (V9/V14, fuentes sii.cl en V14). */
    @org.junit.jupiter.params.ParameterizedTest(name = "{0}: {1}")
    @org.junit.jupiter.params.provider.CsvSource({
            "2020, 0.1075", "2021, 0.115", "2022, 0.1225", "2023, 0.13", "2024, 0.1375",
            "2025, 0.145", "2026, 0.1525", "2027, 0.16", "2028, 0.17" })
    void feeRetentionRatePerLoadedYear(int year, BigDecimal expected) {
        assertEquals(0, expected.compareTo(
                legalParameters.require(LegalParameterCode.FEES_RETENTION_RATE, LocalDate.of(year, 1, 1))));
        assertEquals(0, expected.compareTo(
                legalParameters.require(LegalParameterCode.FEES_RETENTION_RATE, LocalDate.of(year, 12, 31))));
    }

    @Test
    void feeRetentionRateOutOfRangeIs422() {
        // 2019 no se cargó (sin fuente oficial con la tasa de ese año).
        assertThrows(LegalParameterMissingException.class,
                () -> legalParameters.require(LegalParameterCode.FEES_RETENTION_RATE, LocalDate.of(2019, 12, 31)));
    }

    @Test
    void periodBeforeTheFirstLoadedValueIsA422() {
        assertTrue(legalParameters.find(LegalParameterCode.SIS_EMPLOYER_RATE, LocalDate.of(2025, 12, 31)).isEmpty());
        assertThrows(LegalParameterMissingException.class,
                () -> legalParameters.incomeTaxBrackets(LocalDate.of(2025, 12, 31)));
    }

    @Test
    void everyMonthOf2026HasTheValuesNeededToCalculate() {
        for (int month = 1; month <= 12; month++) {
            LocalDate date = LocalDate.of(2026, month, 1);
            com.casrusil.siierpai.modules.payroll.domain.model.PayrollLegalRates rates =
                    com.casrusil.siierpai.modules.payroll.domain.model.PayrollLegalRates.load(legalParameters, date);
            assertEquals(0, new BigDecimal("0.1127").compareTo(rates.afpWorkerRate().apply("Habitat")), "mes " + month);
        }
    }

    @Test
    void exampleLiquidationIsCalculatedAndStoredWithItsBreakdown() {
        String companyId = UUID.randomUUID().toString();
        Employee saved = employees.save(Employee.builder().companyId(companyId).rut("12345678-5")
                .fullName("Pérez Soto Ana").baseSalary(new BigDecimal("1400000")).afp("Habitat")
                .healthSystem("Fonasa").familyLoads(0).contractType("INDEFINIDO")
                .hireDate(LocalDate.of(2022, 3, 1)).mealAllowance(new BigDecimal("50000"))
                .transportAllowance(new BigDecimal("40000")).build());

        payroll.openPeriod(OpenPayrollPeriodRequest.builder().year(2026).month(11)
                .ufValue(new BigDecimal("41439.89")).utmValue(new BigDecimal("72440")).build(), companyId);
        List<PayslipResponse> result = payroll.calculatePayrollForPeriod(PayrollProcessRequest.builder()
                .year(2026).month(11)
                .variables(List.of(new PayrollVariables(saved.getId(), 30, new BigDecimal("5"), null)))
                .build(), companyId);

        PayslipResponse r = result.get(0);
        assertEquals(0, new BigDecimal("1677448").compareTo(r.getTaxableIncome()));
        assertEquals(0, new BigDecimal("15319").compareTo(r.getSingleTax()));
        assertEquals(0, new BigDecimal("1435595").compareTo(r.getNetSalary()));

        Payslip stored = payslips.findByEmployeeId(UUID.nameUUIDFromBytes(saved.getId().toString().getBytes()).toString()).get(0);
        assertEquals(0, new BigDecimal("58333").compareTo(stored.getOvertimePay()));
        assertEquals(0, new BigDecimal("40259").compareTo(stored.getEmployerAfc()));
        assertEquals("D", stored.getFamilyAllowanceBracket());
    }
}
