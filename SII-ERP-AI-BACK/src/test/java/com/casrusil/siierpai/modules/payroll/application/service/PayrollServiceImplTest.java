package com.casrusil.siierpai.modules.payroll.application.service;

import com.casrusil.siierpai.modules.payroll.domain.dto.EmployeeRequest;
import com.casrusil.siierpai.modules.payroll.domain.dto.PayrollPeriodRequest;
import com.casrusil.siierpai.modules.payroll.domain.dto.PayrollProcessRequest;
import com.casrusil.siierpai.modules.payroll.domain.dto.PayslipResponse;
import com.casrusil.siierpai.modules.payroll.domain.model.Employee;
import com.casrusil.siierpai.modules.payroll.domain.model.PayrollPeriod;
import com.casrusil.siierpai.modules.payroll.domain.model.Payslip;
import com.casrusil.siierpai.modules.payroll.domain.port.EmployeeRepositoryPort;
import com.casrusil.siierpai.modules.payroll.domain.port.PayrollPeriodRepositoryPort;
import com.casrusil.siierpai.modules.payroll.domain.port.PayslipRepositoryPort;
import com.casrusil.siierpai.modules.payroll.infrastructure.config.PayrollParametersProvider;
import com.casrusil.siierpai.modules.payroll.infrastructure.previred.PreviredFileGenerator;
import com.casrusil.siierpai.shared.domain.event.PayrollPeriodClosedEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PayrollServiceImplTest {

    private static final String COMPANY = "11111111-2222-3333-4444-555555555555";

    @Mock private EmployeeRepositoryPort employeeRepository;
    @Mock private PayrollPeriodRepositoryPort periodRepository;
    @Mock private PayslipRepositoryPort payslipRepository;
    @Mock private ApplicationEventPublisher eventPublisher;
    @Mock private PayslipPdfExporter pdfExporter;

    private PayrollServiceImpl service;
    private PayrollPeriod december;

    @BeforeEach
    void setUp() {
        service = new PayrollServiceImpl(employeeRepository, periodRepository, payslipRepository, eventPublisher,
                new PreviredFileGenerator(), new PayrollParametersProvider(), pdfExporter);
        december = PayrollPeriod.builder().id(10L).companyId(COMPANY).period(YearMonth.of(2026, 12))
                .ufValue(new BigDecimal("41439.89")).utmValue(new BigDecimal("72802"))
                .minimumWage(new BigDecimal("553553")).build();
    }

    private Employee employee(long id, boolean active) {
        return Employee.builder().id(id).companyId(COMPANY).rut("12345678-5").fullName("Ana Pérez Soto")
                .baseSalary(new BigDecimal("1000000")).afp("Habitat").healthSystem("FONASA")
                .contractType("INDEFINIDO").active(active).build();
    }

    private static PayrollProcessRequest dec2026() {
        return PayrollProcessRequest.builder().year(2026).month(12).build();
    }

    @Test
    void creaTrabajadorConRutNormalizado() {
        when(employeeRepository.findAllByCompanyId(COMPANY)).thenReturn(List.of());
        when(employeeRepository.save(any())).thenAnswer(inv -> {
            Employee e = inv.getArgument(0);
            e.setId(1L);
            return e;
        });

        var response = service.createEmployee(new EmployeeRequest("12.345.678-5", " Ana Pérez ",
                new BigDecimal("900000"), "Habitat", "fonasa", null, 0, "indefinido", null), COMPANY);

        assertThat(response.rut()).isEqualTo("12345678-5");
        assertThat(response.fullName()).isEqualTo("Ana Pérez");
        assertThat(response.afpRecognized()).isTrue();
        assertThat(response.active()).isTrue();
    }

    @Test
    void rechazaRutInvalidoORepetido() {
        assertThatThrownBy(() -> service.createEmployee(new EmployeeRequest("12345678-9", "X",
                BigDecimal.TEN, "Habitat", "FONASA", null, 0, null, null), COMPANY))
                .isInstanceOf(IllegalArgumentException.class);

        when(employeeRepository.findAllByCompanyId(COMPANY)).thenReturn(List.of(employee(1L, true)));
        assertThatThrownBy(() -> service.createEmployee(new EmployeeRequest("12.345.678-5", "Otra",
                BigDecimal.TEN, "Habitat", "FONASA", null, 0, null, null), COMPANY))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void abrePeriodoConIndicadoresDelMes() {
        when(periodRepository.findByPeriodAndCompanyId(YearMonth.of(2026, 12), COMPANY)).thenReturn(Optional.empty());
        when(periodRepository.save(any())).thenAnswer(inv -> {
            PayrollPeriod p = inv.getArgument(0);
            p.setId(10L);
            return p;
        });

        var response = service.openPeriod(new PayrollPeriodRequest(2026, 12, new BigDecimal("41439.89"),
                new BigDecimal("72802"), new BigDecimal("553553")), COMPANY);

        assertThat(response.period()).isEqualTo("2026-12");
        assertThat(response.closed()).isFalse();
    }

    @Test
    void calculaSoloTrabajadoresActivosYReemplazaLasLiquidacionesAnteriores() {
        when(periodRepository.findByPeriodAndCompanyId(YearMonth.of(2026, 12), COMPANY))
                .thenReturn(Optional.of(december));
        when(employeeRepository.findAllByCompanyId(COMPANY)).thenReturn(List.of(employee(1L, true),
                employee(2L, false)));
        when(payslipRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        List<PayslipResponse> result = service.calculatePayrollForPeriod(dec2026(), COMPANY);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getEmployeeId()).isEqualTo(1L);
        assertThat(result.get(0).getNetSalary()).isEqualByComparingTo("988818");
        verify(payslipRepository).deleteByPeriodIdAndCompanyId(10L, COMPANY);
        verify(payslipRepository, times(1)).save(any());
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void noCalculaEnUnPeriodoCerradoNiInexistente() {
        when(periodRepository.findByPeriodAndCompanyId(YearMonth.of(2026, 12), COMPANY))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.calculatePayrollForPeriod(dec2026(), COMPANY))
                .hasMessageContaining("no está abierto");

        december.setClosed(true);
        when(periodRepository.findByPeriodAndCompanyId(YearMonth.of(2026, 12), COMPANY))
                .thenReturn(Optional.of(december));
        assertThatThrownBy(() -> service.calculatePayrollForPeriod(dec2026(), COMPANY))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void alCerrarPublicaLosTotalesParaElAsiento() {
        Payslip payslip = Payslip.builder().id(5L).companyId(COMPANY).periodId(10L).employeeRef(1L)
                .taxableIncome(new BigDecimal("1219115")).nonTaxableIncome(BigDecimal.ZERO)
                .afpDiscount(new BigDecimal("137394")).healthDiscount(new BigDecimal("85338"))
                .unemploymentInsurance(new BigDecimal("7315")).singleTax(new BigDecimal("250"))
                .netSalary(new BigDecimal("988818")).employerSis(new BigDecimal("21822"))
                .employerPension(new BigDecimal("20847")).employerUnemployment(new BigDecimal("29259"))
                .employerMutual(new BigDecimal("11338")).build();
        when(periodRepository.findByPeriodAndCompanyId(YearMonth.of(2026, 12), COMPANY))
                .thenReturn(Optional.of(december));
        when(payslipRepository.findByPeriodIdAndCompanyId(10L, COMPANY)).thenReturn(List.of(payslip));
        when(periodRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var response = service.closePeriod(dec2026(), COMPANY);

        assertThat(response.closed()).isTrue();
        ArgumentCaptor<PayrollPeriodClosedEvent> captor = ArgumentCaptor.forClass(PayrollPeriodClosedEvent.class);
        verify(eventPublisher).publishEvent(captor.capture());
        PayrollPeriodClosedEvent event = captor.getValue();
        assertThat(event.periodId()).isEqualTo(10L);
        assertThat(event.netSalary()).isEqualByComparingTo("988818");
        assertThat(event.employerContributions()).isEqualByComparingTo("83266");
    }

    @Test
    void noCierraUnPeriodoSinLiquidaciones() {
        when(periodRepository.findByPeriodAndCompanyId(YearMonth.of(2026, 12), COMPANY))
                .thenReturn(Optional.of(december));
        when(payslipRepository.findByPeriodIdAndCompanyId(10L, COMPANY)).thenReturn(List.of());

        assertThatThrownBy(() -> service.closePeriod(dec2026(), COMPANY)).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void previredUsaLasBasesTopadasYUnaLineaPorTrabajador() {
        Employee ana = employee(1L, true);
        ana.setBaseSalary(new BigDecimal("5000000"));
        Payslip payslip = com.casrusil.siierpai.modules.payroll.domain.service.ChileanPayrollCalculator.calculate(
                ana, december, new PayrollParametersProvider().current());
        when(periodRepository.findByPeriodAndCompanyId(YearMonth.of(2026, 12), COMPANY))
                .thenReturn(Optional.of(december));
        when(payslipRepository.findByPeriodIdAndCompanyId(10L, COMPANY)).thenReturn(List.of(payslip));
        when(employeeRepository.findAllByCompanyId(COMPANY)).thenReturn(List.of(ana));

        String file = new String(service.generatePreviredFile(dec2026(), COMPANY), StandardCharsets.ISO_8859_1);

        String[] lines = file.split("\r\n");
        assertThat(lines).hasSize(1);
        String[] fields = lines[0].split(";", -1);
        assertThat(fields).hasSize(105);
        assertThat(fields[0]).isEqualTo("12345678");
        assertThat(fields[19]).isEqualTo("3729590");
        assertThat(fields[45]).isEqualTo("5219115");
    }
}
