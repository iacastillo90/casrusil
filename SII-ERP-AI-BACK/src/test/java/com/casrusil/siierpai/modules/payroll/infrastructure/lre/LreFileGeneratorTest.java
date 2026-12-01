package com.casrusil.siierpai.modules.payroll.infrastructure.lre;

import com.casrusil.siierpai.modules.payroll.domain.model.Employee;
import com.casrusil.siierpai.modules.payroll.domain.model.Payslip;
import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LreFileGeneratorTest {

    private final LreFileGenerator gen = new LreFileGenerator();

    private static Employee employee() {
        return Employee.builder().id(1L).rut("12.345.678-5").fullName("Ana Pérez").afp("Habitat")
                .healthSystem("Fonasa").familyLoads(1).hireDate(LocalDate.of(2022, 3, 1)).build();
    }

    private static Payslip payslip() {
        return Payslip.builder().workedDays(30)
                .baseSalary(bd(1_400_000)).overtimePay(bd(58_333)).gratification(bd(219_115)).otherTaxableIncome(bd(0))
                .mealAllowance(bd(50_000)).transportAllowance(bd(40_000)).familyAllowance(bd(0))
                .familyAllowanceBracket("D").nonTaxableIncome(bd(90_000)).taxableIncome(bd(1_677_448))
                .afpDiscount(bd(189_048)).healthLegalDiscount(bd(117_421)).healthDiscount(bd(117_421))
                .unemploymentInsurance(bd(10_065)).singleTax(bd(15_319)).totalDiscounts(bd(331_853))
                .netSalary(bd(1_435_595)).employerAfc(bd(40_259)).employerSis(bd(30_026)).build();
    }

    private static BigDecimal bd(long v) {
        return BigDecimal.valueOf(v);
    }

    private String value(String row, int code) {
        List<Integer> codes = gen.codes();
        return row.split(";", -1)[codes.indexOf(code)];
    }

    @Test
    void headerAndRowHaveTheSameColumnsSeparatedBySemicolon() {
        String header = gen.header();
        String row = gen.row(employee(), payslip());
        int columns = gen.codes().size();
        assertEquals(columns, header.split(";", -1).length);
        assertEquals(columns, row.split(";", -1).length);
        assertTrue(header.startsWith("Rut trabajador(1101);Fecha inicio contrato(1102)"));
    }

    @Test
    void rowCarriesManualFormatsAndAmounts() {
        String row = gen.row(employee(), payslip());
        assertEquals("12345678-5", value(row, 1101), "RUT sin puntos, con guion");
        assertEquals("01/03/2022", value(row, 1102), "fecha dd/mm/aaaa");
        assertEquals("14", value(row, 1141), "Habitat = 14");
        assertEquals("102", value(row, 1143), "Fonasa = 102");
        assertEquals("D", value(row, 1114));
        assertEquals("1400000", value(row, 2101));
        assertEquals("58333", value(row, 2102), "horas extra en sobresueldo");
        assertEquals("219115", value(row, 2106));
        assertEquals("50000", value(row, 2301));
        assertEquals("189048", value(row, 3141));
        assertEquals("15319", value(row, 3161));
        assertEquals("1677448", value(row, 5210));
        assertEquals("1767448", value(row, 5201), "total haberes = imponibles + no imponibles");
        assertEquals("316534", value(row, 5341), "cotizaciones del trabajador");
        assertEquals("70285", value(row, 5410), "aportes del empleador");
        assertEquals("1435595", value(row, 5501));
        assertEquals("", value(row, 1103), "opcional sin dato va vacío");
    }

    @Test
    void fileNameIsEmployerRutAndPeriod() {
        assertEquals("76123456-7_202611.csv", gen.fileName("76.123.456-7", YearMonth.of(2026, 11)));
    }

    @Test
    void unmappedHealthInstitutionIsRejected() {
        Employee e = employee();
        e.setHealthSystem("Isapre Desconocida");
        assertThrows(UnprocessableEntityException.class, () -> gen.row(e, payslip()));
    }
}
