package com.casrusil.siierpai.modules.payroll.application.service;

import com.casrusil.siierpai.modules.payroll.domain.dto.EmployeeResponse;
import com.casrusil.siierpai.modules.payroll.domain.dto.OpenPayrollPeriodRequest;
import com.casrusil.siierpai.modules.payroll.domain.dto.PayrollPeriodResponse;
import com.casrusil.siierpai.modules.payroll.domain.dto.PayrollProcessRequest;
import com.casrusil.siierpai.modules.payroll.domain.dto.PayslipResponse;
import com.casrusil.siierpai.modules.payroll.domain.model.Employee;
import com.casrusil.siierpai.modules.payroll.domain.model.PayrollPeriod;
import com.casrusil.siierpai.modules.payroll.domain.model.Payslip;
import com.casrusil.siierpai.modules.payroll.domain.model.PayrollLegalRates;
import com.casrusil.siierpai.modules.payroll.domain.model.PayrollVariables;
import com.casrusil.siierpai.modules.payroll.domain.port.EmployeeRepositoryPort;
import com.casrusil.siierpai.modules.payroll.domain.port.PayrollPeriodRepositoryPort;
import com.casrusil.siierpai.modules.payroll.domain.port.PayslipRepositoryPort;
import com.casrusil.siierpai.modules.payroll.domain.port.TaxParameterProviderPort;
import com.casrusil.siierpai.modules.payroll.infrastructure.previred.PreviredFileGenerator;
import com.casrusil.siierpai.shared.domain.event.PayrollCalculatedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PayrollServiceImpl implements PayrollUseCase {

    private final EmployeeRepositoryPort employeeRepository;
    private final PayrollPeriodRepositoryPort periodRepository;
    private final PayslipRepositoryPort payslipRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final PreviredFileGenerator previredFileGenerator;
    private final TaxParameterProviderPort taxParameterProvider;
    /** Tasas, topes y tramos vigentes (legal_parameters). Reemplaza las tasas fijas F01–F03. */
    private final com.casrusil.siierpai.modules.integration_chile_data.domain.port.out.LegalParameterProvider legalParameters;

    private final com.casrusil.siierpai.modules.payroll.infrastructure.lre.LreFileGenerator lreFileGenerator;
    private final com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository companyRepository;

    private final com.casrusil.siierpai.modules.payroll.domain.service.SeveranceCalculator severanceCalculator =
            new com.casrusil.siierpai.modules.payroll.domain.service.SeveranceCalculator();

    private final com.casrusil.siierpai.modules.payroll.domain.service.PayslipCalculator calculator =
            new com.casrusil.siierpai.modules.payroll.domain.service.PayslipCalculator();

    @Override
    @Transactional
    public PayrollPeriodResponse openPeriod(OpenPayrollPeriodRequest request, String companyId) {
        YearMonth ym = YearMonth.of(request.getYear(), request.getMonth());

        java.util.Optional<PayrollPeriod> existing = periodRepository.findByPeriodAndCompanyId(ym, companyId);
        if (existing.isPresent()) {
            PayrollPeriod period = existing.get();
            if (period.isClosed()) {
                throw new IllegalStateException("El período " + ym + " ya está cerrado");
            }
            return PayrollPeriodResponse.from(period);
        }

        BigDecimal ufValue = request.getUfValue();
        BigDecimal utmValue = request.getUtmValue();
        if (ufValue == null || utmValue == null) {
            TaxParameterProviderPort.TaxParameters params = taxParameterProvider.findForYear(ym.getYear())
                    .orElseThrow(() -> new IllegalArgumentException(
                            "No hay parámetros tributarios (UF/UTM) para " + ym.getYear()
                                    + ". Envía ufValue y utmValue o carga los parámetros del año."));
            ufValue = ufValue != null ? ufValue : params.ufValue();
            utmValue = utmValue != null ? utmValue : params.utmValue();
        }

        PayrollPeriod period = PayrollPeriod.builder()
                .companyId(companyId)
                .period(ym)
                .ufValue(ufValue)
                .utmValue(utmValue)
                .isClosed(false)
                .build();

        return PayrollPeriodResponse.from(periodRepository.save(period));
    }

    @Override
    @Transactional
    public List<PayslipResponse> calculatePayrollForPeriod(PayrollProcessRequest request, String companyId) {
        YearMonth ym = YearMonth.of(request.getYear(), request.getMonth());
        
        PayrollPeriod period = periodRepository.findByPeriodAndCompanyId(ym, companyId)
                .orElseThrow(() -> new com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException("Período de remuneraciones no encontrado"));

        if (period.isClosed()) {
            throw new IllegalStateException("El período " + ym + " ya está cerrado");
        }

        List<Employee> employees = employeeRepository.findAllByCompanyId(companyId);
        PayrollLegalRates rates = ratesFor(period);
        java.util.Map<Long, PayrollVariables> variables = variablesById(request);

        List<Payslip> calculatedPayslips = employees.stream()
                .map(emp -> calculatePayslip(emp, period, variables.get(emp.getId()), rates))
                .map(payslipRepository::save)
                .collect(Collectors.toList());

        List<PayslipResponse> responses = calculatedPayslips.stream()
                .map(payslip -> mapToResponse(payslip, findEmployee(employees, payslip), period))
                .collect(Collectors.toList());

        // --- EVENT PUBLICATION ---
        BigDecimal totalNet = calculatedPayslips.stream().map(Payslip::getNetSalary).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalTaxable = calculatedPayslips.stream().map(Payslip::getTaxableIncome).reduce(BigDecimal.ZERO, BigDecimal::add);
        
        eventPublisher.publishEvent(new PayrollCalculatedEvent(
                companyId,
                period.getPeriod(),
                Collections.emptyMap(), // Can be expanded to group total AFP, Total Fonasa
                totalNet,
                totalTaxable
        ));
        
        return responses;
    }

    @Override
    @Transactional(readOnly = true)
    public List<PayslipResponse> getPayslipsForPeriod(int year, int month, String companyId) {
        YearMonth ym;
        try {
            ym = YearMonth.of(year, month);
        } catch (java.time.DateTimeException e) {
            throw new IllegalArgumentException("Período inválido: " + month + "/" + year);
        }
        PayrollPeriod period = periodRepository.findByPeriodAndCompanyId(ym, companyId).orElse(null);
        if (period == null) {
            return List.of();
        }
        List<Employee> employees = employeeRepository.findAllByCompanyId(companyId);
        // Recalcular guarda liquidaciones nuevas: se devuelve la última (mayor id) de cada empleado.
        java.util.Map<UUID, Payslip> latest = new java.util.LinkedHashMap<>();
        for (Payslip p : payslipRepository.findByPeriodIdAndCompanyId(period.getId(), companyId)) {
            latest.merge(p.getEmployeeId(), p, (a, b) -> (b.getId() != null && (a.getId() == null
                    || b.getId() > a.getId())) ? b : a);
        }
        return latest.values().stream()
                .map(payslip -> mapToResponse(payslip, findEmployee(employees, payslip), period))
                .collect(Collectors.toList());
    }

    @Override
    public byte[] generatePreviredFile(PayrollProcessRequest request, String companyId) {
        YearMonth ym = YearMonth.of(request.getYear(), request.getMonth());

        PayrollPeriod period = periodRepository.findByPeriodAndCompanyId(ym, companyId)
                .orElseThrow(() -> new com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException("Período de remuneraciones no encontrado"));

        List<Employee> employees = employeeRepository.findAllByCompanyId(companyId);
        PayrollLegalRates rates = ratesFor(period);
        java.util.Map<Long, PayrollVariables> variables = variablesById(request);

        // Se genera una línea de 105 campos por trabajador con su liquidación del período.
        StringBuilder sb = new StringBuilder();
        for (Employee employee : employees) {
            Payslip payslip = calculatePayslip(employee, period, variables.get(employee.getId()), rates);
            sb.append(previredFileGenerator.generateLine(employee, payslip, period));
            sb.append("\r\n"); // PreviRed usa fin de línea CRLF.
        }

        // PreviRed publica el archivo en formato de texto plano y su carga histórica
        // usa el juego de caracteres ANSI/Windows-1252 (compatible con ISO-8859-1
        // para los nombres usados en Chile). Se deja configurable por si Previred
        // cambia el requisito: payroll.previred.charset.
        return sb.toString().getBytes(previredCharset());
    }

    private static final String DEFAULT_PREVIRED_CHARSET = "windows-1252";

    @org.springframework.beans.factory.annotation.Value("${payroll.previred.charset:" + DEFAULT_PREVIRED_CHARSET + "}")
    private String previredCharsetName;

    private java.nio.charset.Charset previredCharset() {
        try {
            return java.nio.charset.Charset.forName(previredCharsetName);
        } catch (Exception invalidCharset) {
            return java.nio.charset.Charset.forName(DEFAULT_PREVIRED_CHARSET);
        }
    }

    @Override
    public com.casrusil.siierpai.modules.payroll.domain.model.SeveranceResult calculateSeverance(
            com.casrusil.siierpai.modules.payroll.domain.dto.SeveranceRequest request, String companyId) {
        Employee employee = employeeRepository.findByIdAndCompanyId(request.getEmployeeId(), companyId)
                .orElseThrow(() -> new com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException(
                        "Trabajador no encontrado"));
        if (employee.getHireDate() == null) {
            throw new com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException(
                    "El trabajador no tiene fecha de inicio de contrato; es necesaria para el finiquito");
        }
        BigDecimal remuneration = request.getLastMonthlyRemuneration() != null
                ? request.getLastMonthlyRemuneration()
                : nz(employee.getBaseSalary()).add(nz(employee.getMealAllowance())).add(nz(employee.getTransportAllowance()));
        BigDecimal capUf = legalParameters.require(
                com.casrusil.siierpai.modules.integration_chile_data.domain.model.LegalParameterCode.SEVERANCE_CAP_UF,
                request.getTerminationDate());
        java.util.Set<java.time.LocalDate> holidays = request.getHolidays() == null
                ? java.util.Set.of() : java.util.Set.copyOf(request.getHolidays());
        return severanceCalculator.calculate(employee.getHireDate(), request.getTerminationDate(), request.getCause(),
                request.isNoticeGiven(), remuneration, request.getUfValue(), capUf,
                request.getPendingVacationDays(), holidays);
    }

    @Override
    public LreFile generateLreFile(PayrollProcessRequest request, String companyId) {
        YearMonth ym = YearMonth.of(request.getYear(), request.getMonth());
        PayrollPeriod period = periodRepository.findByPeriodAndCompanyId(ym, companyId)
                .orElseThrow(() -> new com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException(
                        "Período de remuneraciones no encontrado"));
        String companyRut = companyRepository
                .findById(com.casrusil.siierpai.shared.domain.valueobject.CompanyId.fromString(companyId))
                .map(com.casrusil.siierpai.modules.sso.domain.model.Company::getRut)
                .orElseThrow(() -> new com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException(
                        "Empresa no encontrada"));
        List<Employee> employees = employeeRepository.findAllByCompanyId(companyId);
        PayrollLegalRates rates = ratesFor(period);
        java.util.Map<Long, PayrollVariables> variables = variablesById(request);

        StringBuilder sb = new StringBuilder(lreFileGenerator.header()).append("\r\n");
        for (Employee employee : employees) {
            Payslip payslip = calculatePayslip(employee, period, variables.get(employee.getId()), rates);
            sb.append(lreFileGenerator.row(employee, payslip)).append("\r\n");
        }
        // El manual LRE exige codificación ANSI.
        return new LreFile(lreFileGenerator.fileName(companyRut, ym),
                sb.toString().getBytes(java.nio.charset.Charset.forName("windows-1252")));
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    @Override
    public List<EmployeeResponse> getEmployees(String companyId) {
        return employeeRepository.findAllByCompanyId(companyId).stream()
                .map(EmployeeResponse::from)
                .toList();
    }

    @Override
    public List<PayslipResponse> getMyPayslips(String companyId, java.util.UUID userId) {
        com.casrusil.siierpai.modules.payroll.domain.model.Employee employee = employeeRepository
                .findByCompanyIdAndUserId(companyId, userId)
                .orElseThrow(() -> new com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException(
                        "No hay un empleado vinculado al usuario autenticado"));
        java.util.Map<Long, PayrollPeriod> periodsById = new java.util.HashMap<>();
        return payslipRepository.findByEmployeeId(convertToUUID(employee.getId()).toString()).stream()
                .map(payslip -> {
                    PayrollPeriod period = payslip.getPeriodId() == null ? null
                            : periodsById.computeIfAbsent(payslip.getPeriodId(),
                                    periodId -> periodRepository.findByIdAndCompanyId(periodId, companyId).orElse(null));
                    return mapToResponse(payslip, employee, period);
                })
                .collect(Collectors.toList());
    }

    /** Valores legales vigentes al primer día del período (422 si falta alguno). */
    PayrollLegalRates ratesFor(PayrollPeriod period) {
        return PayrollLegalRates.load(legalParameters, period.getPeriod().atDay(1));
    }

    private static java.util.Map<Long, PayrollVariables> variablesById(PayrollProcessRequest request) {
        java.util.Map<Long, PayrollVariables> byId = new java.util.HashMap<>();
        if (request.getVariables() != null) {
            for (PayrollVariables v : request.getVariables()) {
                if (v != null && v.employeeId() != null) {
                    byId.put(v.employeeId(), v);
                }
            }
        }
        return byId;
    }

    private Payslip calculatePayslip(Employee employee, PayrollPeriod period, PayrollVariables variables,
            PayrollLegalRates rates) {
        Payslip payslip = calculator.calculate(employee, period,
                variables != null ? variables : PayrollVariables.none(employee.getId()), rates);
        payslip.setEmployeeId(convertToUUID(employee.getId()));
        return payslip;
    }

    /**
     * Converts a Long employee ID to a UUID for consistency with the payslip model.
     * Uses name-based UUID generation from the employee ID string representation.
     */
    private UUID convertToUUID(Long employeeId) {
        return UUID.nameUUIDFromBytes(employeeId.toString().getBytes());
    }

    /** Empleado al que pertenece una liquidación (por id de nómina). */
    private Employee findEmployee(List<Employee> employees, Payslip payslip) {
        return employees.stream()
                .filter(employee -> convertToUUID(employee.getId()).equals(payslip.getEmployeeId()))
                .findFirst()
                .orElse(null);
    }

    private PayslipResponse mapToResponse(Payslip payslip, Employee employee, PayrollPeriod period) {
        return PayslipResponse.builder()
                .id(payslip.getId())
                .employeeName(employee != null ? employee.getFullName() : null)
                .rut(employee != null ? employee.getRut() : null)
                .period(period != null && period.getPeriod() != null ? period.getPeriod().toString() : null)
                .taxableIncome(payslip.getTaxableIncome())
                .nonTaxableIncome(payslip.getNonTaxableIncome())
                .totalDiscounts(payslip.getTotalDiscounts())
                .netSalary(payslip.getNetSalary())
                .workedDays(payslip.getWorkedDays())
                .baseSalary(payslip.getBaseSalary())
                .overtimePay(payslip.getOvertimePay())
                .otherTaxableIncome(payslip.getOtherTaxableIncome())
                .gratification(payslip.getGratification())
                .mealAllowance(payslip.getMealAllowance())
                .transportAllowance(payslip.getTransportAllowance())
                .familyAllowance(payslip.getFamilyAllowance())
                .afpDiscount(payslip.getAfpDiscount())
                .healthDiscount(payslip.getHealthDiscount())
                .unemploymentInsurance(payslip.getUnemploymentInsurance())
                .taxBase(payslip.getTaxBase())
                .singleTax(payslip.getSingleTax())
                .employerAfc(payslip.getEmployerAfc())
                .employerSis(payslip.getEmployerSis())
                .employerAfpIndividual(payslip.getEmployerAfpIndividual())
                .employerLifeExpectancy(payslip.getEmployerLifeExpectancy())
                .employerProtectedReturn(payslip.getEmployerProtectedReturn())
                .build();
    }
}
