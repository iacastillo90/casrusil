package com.casrusil.siierpai.modules.payroll.infrastructure.previred;

import com.casrusil.siierpai.modules.payroll.domain.model.Employee;
import com.casrusil.siierpai.modules.payroll.domain.model.PayrollPeriod;
import com.casrusil.siierpai.modules.payroll.domain.model.Payslip;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Posiciones según el formato PreviRed de largo variable, versión 101 (nov-2026). */
class PreviredFileGeneratorTest {

    private final PreviredFileGenerator gen = new PreviredFileGenerator();

    private static BigDecimal bd(long v) {
        return BigDecimal.valueOf(v);
    }

    private static Payslip payslip() {
        return Payslip.builder().workedDays(30).afpTaxableBase(bd(1_677_448)).afcTaxableBase(bd(1_677_448))
                .afpDiscount(bd(189_048)).employerAfpIndividual(bd(1_677)).employerSis(bd(30_026))
                .healthLegalDiscount(bd(117_421)).healthDiscount(bd(117_421)).unemploymentInsurance(bd(10_065))
                .employerAfc(bd(40_259)).employerLifeExpectancy(bd(11_910)).employerProtectedReturn(bd(3_187))
                .familyAllowance(bd(0)).familyAllowanceBracket("D").build();
    }

    private static PayrollPeriod period() {
        return PayrollPeriod.builder().period(YearMonth.of(2026, 11)).build();
    }

    private static String f(String line, int n) {
        return line.split(";", -1)[n - 1];
    }

    @Test
    void fonasaWorkerLineHas105FieldsInSpecPositions() {
        Employee e = Employee.builder().rut("12.345.678-5").fullName("Pérez Soto Ana María").gender("f")
                .afp("Habitat").healthSystem("Fonasa").familyLoads(0).build();
        String line = gen.generateLine(e, payslip(), period());

        assertEquals(105, line.split(";", -1).length);
        assertEquals("12345678", f(line, 1));
        assertEquals("5", f(line, 2));
        assertEquals("Pérez", f(line, 3));
        assertEquals("Soto", f(line, 4));
        assertEquals("Ana María", f(line, 5));
        assertEquals("F", f(line, 6));
        assertEquals("01", f(line, 8));
        assertEquals("112026", f(line, 9));
        assertEquals("AFP", f(line, 11));
        assertEquals("30", f(line, 13));
        assertEquals("00", f(line, 14));
        assertEquals("D", f(line, 18));
        assertEquals("05", f(line, 26), "Habitat = 05");
        assertEquals("1677448", f(line, 27));
        assertEquals("190725", f(line, 28), "AFP trabajador + 0,1% empleador");
        assertEquals("30026", f(line, 29), "SIS");
        assertEquals("0", f(line, 30), "cuenta 2 AFP (antes se escribía salud aquí)");
        assertEquals("1677448", f(line, 64));
        assertEquals("117421", f(line, 70), "cotización Fonasa");
        assertEquals("07", f(line, 75), "Fonasa = 07");
        assertEquals("1", f(line, 93), "jornada completa");
        assertEquals("11910", f(line, 94), "expectativa de vida");
        assertEquals("3187", f(line, 95), "rentabilidad protegida");
        assertEquals("1677448", f(line, 100));
        assertEquals("10065", f(line, 101));
        assertEquals("40259", f(line, 102));
        assertEquals("", f(line, 105), "alfanumérico sin dato va vacío");
    }

    @Test
    void isapreWorkerGoesToFields75To81() {
        Employee e = Employee.builder().rut("11111111-1").fullName("Rojas Diaz Juan").gender("M")
                .afp("Modelo").healthSystem("Isapre Colmena").build();
        Payslip p = payslip();
        p.setHealthDiscount(bd(207_199));
        p.setHealthLegalDiscount(bd(117_421));
        String line = gen.generateLine(e, p, period());

        assertEquals("34", f(line, 26), "Modelo = 34");
        assertEquals("0", f(line, 70), "sin Fonasa");
        assertEquals("04", f(line, 75), "Colmena = 04");
        assertEquals("1677448", f(line, 77));
        assertEquals("207199", f(line, 79));
        assertEquals("117421", f(line, 80));
        assertEquals("89778", f(line, 81));
    }
}
