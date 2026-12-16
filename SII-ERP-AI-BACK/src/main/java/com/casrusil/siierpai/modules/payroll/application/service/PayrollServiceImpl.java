package com.casrusil.siierpai.modules.payroll.application.service;

import com.casrusil.siierpai.modules.payroll.domain.dto.EmployeeRequest;
import com.casrusil.siierpai.modules.payroll.domain.dto.EmployeeResponse;
import com.casrusil.siierpai.modules.payroll.domain.dto.PayrollPeriodRequest;
import com.casrusil.siierpai.modules.payroll.domain.dto.PayrollPeriodResponse;
import com.casrusil.siierpai.modules.payroll.domain.dto.PayrollProcessRequest;
import com.casrusil.siierpai.modules.payroll.domain.dto.PayslipResponse;
import com.casrusil.siierpai.modules.payroll.domain.model.ContractType;
import com.casrusil.siierpai.modules.payroll.domain.model.Employee;
import com.casrusil.siierpai.modules.payroll.domain.model.PayrollPeriod;
import com.casrusil.siierpai.modules.payroll.domain.model.Payslip;
import com.casrusil.siierpai.modules.payroll.domain.port.EmployeeRepositoryPort;
import com.casrusil.siierpai.modules.payroll.domain.port.PayrollPeriodRepositoryPort;
import com.casrusil.siierpai.modules.payroll.domain.port.PayslipRepositoryPort;
import com.casrusil.siierpai.modules.payroll.domain.service.ChileanPayrollCalculator;
import com.casrusil.siierpai.modules.payroll.domain.service.PayrollParameters;
import com.casrusil.siierpai.modules.payroll.infrastructure.config.PayrollParametersProvider;
import com.casrusil.siierpai.modules.payroll.infrastructure.previred.PreviredFileGenerator;
import com.casrusil.siierpai.shared.domain.event.PayrollPeriodClosedEvent;
import com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException;
import com.casrusil.siierpai.shared.domain.valueobject.Rut;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Remuneraciones: trabajadores, períodos, cálculo de liquidaciones, archivo Previred y cierre.
 *
 * <p>Flujo: se abre el período con UF, UTM e ingreso mínimo del mes; se calcula (se puede
 * recalcular cuantas veces haga falta mientras esté abierto, sin duplicar liquidaciones); se
 * exporta Previred desde las liquidaciones guardadas; y al cerrar se publica
 * {@link PayrollPeriodClosedEvent}, que genera el asiento contable una sola vez.
 */
@Service
public class PayrollServiceImpl implements PayrollUseCase {

    private final EmployeeRepositoryPort employeeRepository;
    private final PayrollPeriodRepositoryPort periodRepository;
    private final PayslipRepositoryPort payslipRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final PreviredFileGenerator previredFileGenerator;
    private final PayrollParametersProvider parametersProvider;
    private final PayslipPdfExporter pdfExporter;
    private com.casrusil.siierpai.modules.sso.domain.port.out.UserRepository userRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setUserRepository(com.casrusil.siierpai.modules.sso.domain.port.out.UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public PayrollServiceImpl(EmployeeRepositoryPort employeeRepository,
            PayrollPeriodRepositoryPort periodRepository,
            PayslipRepositoryPort payslipRepository,
            ApplicationEventPublisher eventPublisher,
            PreviredFileGenerator previredFileGenerator,
            PayrollParametersProvider parametersProvider,
            PayslipPdfExporter pdfExporter) {
        this.employeeRepository = employeeRepository;
        this.periodRepository = periodRepository;
        this.payslipRepository = payslipRepository;
        this.eventPublisher = eventPublisher;
        this.previredFileGenerator = previredFileGenerator;
        this.parametersProvider = parametersProvider;
        this.pdfExporter = pdfExporter;
    }

    // ---------------------------------------------------------------- trabajadores

    @Override
    public List<EmployeeResponse> listEmployees(String companyId) {
        PayrollParameters params = parametersProvider.current();
        return employeeRepository.findAllByCompanyId(companyId).stream()
                .map(e -> toResponse(e, params))
                .toList();
    }

    @Override
    @Transactional
    public EmployeeResponse createEmployee(EmployeeRequest request, String companyId) {
        String rut = validRut(request.rut());
        boolean duplicated = employeeRepository.findAllByCompanyId(companyId).stream()
                .anyMatch(e -> Rut.sameRut(e.getRut(), rut));
        if (duplicated) {
            throw new IllegalStateException("Ya existe un trabajador con el RUT " + rut + " en la empresa.");
        }
        Employee employee = Employee.builder().companyId(companyId).active(true).build();
        apply(employee, request, rut);
        return toResponse(employeeRepository.save(employee), parametersProvider.current());
    }

    @Override
    @Transactional
    public EmployeeResponse updateEmployee(Long id, EmployeeRequest request, String companyId) {
        Employee employee = requireEmployee(id, companyId);
        String rut = validRut(request.rut());
        boolean duplicated = employeeRepository.findAllByCompanyId(companyId).stream()
                .anyMatch(e -> !e.getId().equals(id) && Rut.sameRut(e.getRut(), rut));
        if (duplicated) {
            throw new IllegalStateException("Ya existe otro trabajador con el RUT " + rut + " en la empresa.");
        }
        apply(employee, request, rut);
        return toResponse(employeeRepository.save(employee), parametersProvider.current());
    }

    @Override
    @Transactional
    public EmployeeResponse deactivateEmployee(Long id, String companyId) {
        Employee employee = requireEmployee(id, companyId);
        employee.setActive(false);
        return toResponse(employeeRepository.save(employee), parametersProvider.current());
    }

    // ---------------------------------------------------------------- períodos

    @Override
    public List<PayrollPeriodResponse> listPeriods(String companyId) {
        return periodRepository.findAllByCompanyId(companyId).stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional
    public PayrollPeriodResponse openPeriod(PayrollPeriodRequest request, String companyId) {
        YearMonth ym = YearMonth.of(request.year(), request.month());
        PayrollPeriod period = periodRepository.findByPeriodAndCompanyId(ym, companyId)
                .orElseGet(() -> PayrollPeriod.builder().companyId(companyId).period(ym).isClosed(false).build());
        if (period.isClosed()) {
            throw new IllegalStateException("El período " + ym + " ya está cerrado.");
        }
        period.setUfValue(request.ufValue());
        period.setUtmValue(request.utmValue());
        period.setMinimumWage(request.minimumWage());
        return toResponse(periodRepository.save(period));
    }

    @Override
    @Transactional
    public PayrollPeriodResponse closePeriod(PayrollProcessRequest request, String companyId) {
        PayrollPeriod period = requireOpenPeriod(request, companyId);
        List<Payslip> payslips = payslipRepository.findByPeriodIdAndCompanyId(period.getId(), companyId);
        if (payslips.isEmpty()) {
            throw new IllegalStateException("Calcula la nómina de " + period.getPeriod() + " antes de cerrarla.");
        }
        period.setClosed(true);
        PayrollPeriod saved = periodRepository.save(period);

        eventPublisher.publishEvent(new PayrollPeriodClosedEvent(
                companyId,
                saved.getId(),
                saved.getPeriod(),
                sum(payslips, Payslip::getTaxableIncome),
                sum(payslips, Payslip::getNonTaxableIncome),
                sum(payslips, Payslip::getAfpDiscount),
                sum(payslips, Payslip::getHealthDiscount),
                sum(payslips, Payslip::getUnemploymentInsurance),
                sum(payslips, Payslip::getSingleTax),
                sum(payslips, Payslip::getNetSalary),
                sum(payslips, Payslip::getEmployerSis)
                        .add(sum(payslips, Payslip::getEmployerPension))
                        .add(sum(payslips, Payslip::getEmployerUnemployment))
                        .add(sum(payslips, Payslip::getEmployerMutual))));
        return toResponse(saved);
    }

    // ---------------------------------------------------------------- liquidaciones

    @Override
    @Transactional
    public List<PayslipResponse> calculatePayrollForPeriod(PayrollProcessRequest request, String companyId) {
        PayrollPeriod period = requireOpenPeriod(request, companyId);
        PayrollParameters params = parametersProvider.current();
        List<Employee> employees = employeeRepository.findAllByCompanyId(companyId).stream()
                .filter(Employee::isActive)
                .toList();
        if (employees.isEmpty()) {
            throw new IllegalStateException("La empresa no tiene trabajadores activos para calcular la nómina.");
        }

        // Recalcular reemplaza las liquidaciones anteriores del período (antes se duplicaban).
        payslipRepository.deleteByPeriodIdAndCompanyId(period.getId(), companyId);
        Map<Long, Employee> byId = employees.stream().collect(Collectors.toMap(Employee::getId, e -> e));
        return employees.stream()
                .map(e -> ChileanPayrollCalculator.calculate(e, period, params))
                .map(payslipRepository::save)
                .map(p -> toResponse(p, byId.get(p.getEmployeeRef()), period))
                .toList();
    }

    @Override
    public List<PayslipResponse> getPeriodPayslips(PayrollProcessRequest request, String companyId) {
        PayrollPeriod period = requirePeriod(request, companyId);
        Map<Long, Employee> employees = employeesById(companyId);
        return payslipRepository.findByPeriodIdAndCompanyId(period.getId(), companyId).stream()
                .map(p -> toResponse(p, employees.get(p.getEmployeeRef()), period))
                .toList();
    }

    @Override
    public byte[] generatePreviredFile(PayrollProcessRequest request, String companyId) {
        PayrollPeriod period = requirePeriod(request, companyId);
        List<Payslip> payslips = payslipRepository.findByPeriodIdAndCompanyId(period.getId(), companyId);
        if (payslips.isEmpty()) {
            throw new IllegalStateException("Calcula la nómina de " + period.getPeriod()
                    + " antes de generar el archivo Previred.");
        }
        Map<Long, Employee> employees = employeesById(companyId);
        StringBuilder sb = new StringBuilder();
        for (Payslip payslip : payslips) {
            Employee employee = employees.get(payslip.getEmployeeRef());
            if (employee == null) {
                continue;
            }
            sb.append(previredFileGenerator.generateLine(employee, payslip, period)).append("\r\n");
        }
        // Previred espera ISO-8859-1 y fin de línea CRLF.
        return sb.toString().getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
    }

    @Override
    public byte[] payslipPdf(Long payslipId, String companyId) {
        Payslip payslip = payslipRepository.findByIdAndCompanyId(payslipId, companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Liquidación no encontrada"));
        PayrollPeriod period = periodRepository.findByIdAndCompanyId(payslip.getPeriodId(), companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Período no encontrado"));
        Employee employee = payslip.getEmployeeRef() != null
                ? employeeRepository.findByIdAndCompanyId(payslip.getEmployeeRef(), companyId).orElse(null)
                : null;
        return pdfExporter.export(payslip, employee, period);
    }

    @Override
    public List<PayslipResponse> getEmployeePayslips(String employeeId, String companyId) {
        String key = employeeId;
        // Se acepta el id numérico del trabajador o el UUID derivado que guarda la liquidación.
        if (employeeId != null && employeeId.chars().allMatch(Character::isDigit) && !employeeId.isEmpty()) {
            key = ChileanPayrollCalculator.employeeUuid(Long.valueOf(employeeId)).toString();
        }
        return payslipRepository.findByEmployeeId(key).stream()
                .filter(p -> companyId.equals(p.getCompanyId()))
                .map(p -> toResponse(p, null, null))
                .collect(Collectors.toList());
    }

    @Override
    public List<LinkableUser> listLinkableUsers(String companyId) {
        if (userRepository == null) {
            return List.of();
        }
        return userRepository.findAllByCompanyId(new com.casrusil.siierpai.shared.domain.valueobject.CompanyId(java.util.UUID.fromString(companyId))).stream()
                .filter(u -> u.isActive())
                .sorted(java.util.Comparator.comparing(u -> u.getFullName() != null ? u.getFullName() : u.getEmail(),
                        String.CASE_INSENSITIVE_ORDER))
                .map(u -> new LinkableUser(u.getId().getValue().toString(), u.getFullName(), u.getEmail(),
                        u.getRole() != null ? u.getRole().name() : null))
                .toList();
    }

    @Override
    @Transactional
    public EmployeeResponse linkUser(Long employeeId, String userId, String companyId) {
        Employee employee = requireEmployee(employeeId, companyId);
        if (userId == null || userId.isBlank()) {
            employee.setUserId(null);
            return toResponse(employeeRepository.save(employee), parametersProvider.current());
        }
        java.util.UUID uuid;
        try {
            uuid = java.util.UUID.fromString(userId.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("El usuario indicado no es válido.");
        }
        if (userRepository != null) {
            boolean sameCompany = userRepository.findById(new com.casrusil.siierpai.shared.domain.valueobject.UserId(uuid))
                    .filter(u -> u.getCompanyId() != null && companyId.equals(u.getCompanyId().getValue().toString()))
                    .isPresent();
            if (!sameCompany) {
                throw new ResourceNotFoundException("Usuario no encontrado en esta empresa");
            }
        }
        employeeRepository.findByUserIdAndCompanyId(uuid.toString(), companyId)
                .filter(other -> !other.getId().equals(employeeId))
                .ifPresent(other -> {
                    throw new IllegalStateException("Ese usuario ya está vinculado al trabajador " + other.getFullName() + ".");
                });
        employee.setUserId(uuid.toString());
        return toResponse(employeeRepository.save(employee), parametersProvider.current());
    }

    @Override
    public List<PayslipResponse> myPayslips(String userId, String companyId) {
        Employee employee = linkedEmployee(userId, companyId);
        Map<Long, PayrollPeriod> closed = periodRepository.findAllByCompanyId(companyId).stream()
                .filter(PayrollPeriod::isClosed)
                .collect(Collectors.toMap(PayrollPeriod::getId, p -> p));
        String key = ChileanPayrollCalculator.employeeUuid(employee.getId()).toString();
        return payslipRepository.findByEmployeeId(key).stream()
                .filter(p -> companyId.equals(p.getCompanyId()) && closed.containsKey(p.getPeriodId()))
                .sorted(java.util.Comparator.comparing((Payslip p) -> closed.get(p.getPeriodId()).getPeriod()).reversed())
                .map(p -> toResponse(p, employee, closed.get(p.getPeriodId())))
                .collect(Collectors.toList());
    }

    @Override
    public byte[] myPayslipPdf(Long payslipId, String userId, String companyId) {
        Employee employee = linkedEmployee(userId, companyId);
        Payslip payslip = payslipRepository.findByIdAndCompanyId(payslipId, companyId)
                .filter(p -> employee.getId().equals(p.getEmployeeRef()))
                .orElseThrow(() -> new ResourceNotFoundException("Liquidación no encontrada"));
        PayrollPeriod period = periodRepository.findByIdAndCompanyId(payslip.getPeriodId(), companyId)
                .filter(PayrollPeriod::isClosed)
                .orElseThrow(() -> new ResourceNotFoundException("Liquidación no encontrada"));
        return pdfExporter.export(payslip, employee, period);
    }

    private Employee linkedEmployee(String userId, String companyId) {
        return employeeRepository.findByUserIdAndCompanyId(userId, companyId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Tu usuario no está vinculado a una ficha de trabajador. Pídele a RR.HH. que lo vincule."));
    }

    // ---------------------------------------------------------------- apoyo

    private void apply(Employee employee, EmployeeRequest request, String rut) {
        employee.setRut(rut);
        employee.setFullName(request.fullName().trim());
        employee.setBaseSalary(request.baseSalary());
        employee.setAfp(request.afp().trim());
        employee.setHealthSystem(request.healthSystem().trim().toUpperCase());
        boolean isapre = employee.getHealthSystem().contains("ISAPRE");
        employee.setHealthPercentage(isapre ? request.healthPlanUf() : null);
        employee.setFamilyLoads(request.familyLoads() != null ? request.familyLoads() : 0);
        employee.setContractType(ContractType.parse(request.contractType()).name());
        employee.setNonTaxableAllowance(request.nonTaxableAllowance());
    }

    private static String validRut(String rut) {
        if (!Rut.isValid(rut)) {
            throw new IllegalArgumentException("El RUT " + rut + " no es válido (revisa el dígito verificador).");
        }
        return Rut.format(rut);
    }

    private Employee requireEmployee(Long id, String companyId) {
        return employeeRepository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Trabajador no encontrado"));
    }

    private PayrollPeriod requirePeriod(PayrollProcessRequest request, String companyId) {
        YearMonth ym = YearMonth.of(request.getYear(), request.getMonth());
        return periodRepository.findByPeriodAndCompanyId(ym, companyId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "El período " + ym + " no está abierto. Ábrelo con la UF, la UTM y el ingreso mínimo del mes."));
    }

    private PayrollPeriod requireOpenPeriod(PayrollProcessRequest request, String companyId) {
        PayrollPeriod period = requirePeriod(request, companyId);
        if (period.isClosed()) {
            throw new IllegalStateException("El período " + period.getPeriod() + " ya está cerrado.");
        }
        return period;
    }

    private Map<Long, Employee> employeesById(String companyId) {
        return employeeRepository.findAllByCompanyId(companyId).stream()
                .collect(Collectors.toMap(Employee::getId, e -> e));
    }

    private static BigDecimal sum(List<Payslip> payslips, Function<Payslip, BigDecimal> field) {
        return payslips.stream().map(field).filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private EmployeeResponse toResponse(Employee e, PayrollParameters params) {
        return new EmployeeResponse(e.getId(), e.getRut(), e.getFullName(), e.getBaseSalary(), e.getAfp(),
                e.getHealthSystem(), e.getHealthPercentage(), e.getFamilyLoads(),
                ContractType.parse(e.getContractType()).name(), e.getNonTaxableAllowance(), e.isActive(),
                params.knowsAfp(e.getAfp()), e.getUserId());
    }

    private PayrollPeriodResponse toResponse(PayrollPeriod p) {
        return new PayrollPeriodResponse(p.getId(), p.getPeriod().toString(), p.getUfValue(), p.getUtmValue(),
                p.getMinimumWage(), p.isClosed());
    }

    private PayslipResponse toResponse(Payslip p, Employee employee, PayrollPeriod period) {
        BigDecimal employer = java.util.stream.Stream.of(p.getEmployerSis(), p.getEmployerPension(),
                p.getEmployerUnemployment(), p.getEmployerMutual())
                .filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return PayslipResponse.builder()
                .id(p.getId())
                .employeeId(p.getEmployeeRef())
                .employeeName(employee != null ? employee.getFullName() : null)
                .rut(employee != null ? employee.getRut() : null)
                .period(period != null ? period.getPeriod().toString() : null)
                .baseSalary(p.getBaseSalary())
                .gratification(p.getGratification())
                .taxableIncome(p.getTaxableIncome())
                .nonTaxableIncome(p.getNonTaxableIncome())
                .afpDiscount(p.getAfpDiscount())
                .healthDiscount(p.getHealthDiscount())
                .unemploymentInsurance(p.getUnemploymentInsurance())
                .singleTax(p.getSingleTax())
                .totalDiscounts(p.getTotalDiscounts())
                .netSalary(p.getNetSalary())
                .employerContributions(employer)
                .employerCost(p.getEmployerCost())
                .build();
    }
}
