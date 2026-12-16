package com.casrusil.siierpai.modules.payroll.infrastructure.web;

import com.casrusil.siierpai.modules.payroll.application.service.PayrollUseCase;
import com.casrusil.siierpai.modules.payroll.domain.dto.EmployeeRequest;
import com.casrusil.siierpai.modules.payroll.domain.dto.EmployeeResponse;
import com.casrusil.siierpai.modules.payroll.domain.dto.PayrollPeriodRequest;
import com.casrusil.siierpai.modules.payroll.domain.dto.PayrollPeriodResponse;
import com.casrusil.siierpai.modules.payroll.domain.dto.PayrollProcessRequest;
import com.casrusil.siierpai.modules.payroll.domain.dto.PayslipResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Remuneraciones. La empresa sale siempre del JWT (CompanyContext), nunca del cliente.
 */
@RestController
@RequestMapping("/api/v1/payroll")
@PreAuthorize("hasAnyRole('ADMIN','HR')")
public class PayrollController {

    private final PayrollUseCase payrollUseCase;

    public PayrollController(PayrollUseCase payrollUseCase) {
        this.payrollUseCase = payrollUseCase;
    }

    // ---- Trabajadores
    @GetMapping("/employees")
    public List<EmployeeResponse> employees() {
        return payrollUseCase.listEmployees(currentCompanyId());
    }

    @PostMapping("/employees")
    public EmployeeResponse createEmployee(@Valid @RequestBody EmployeeRequest request) {
        return payrollUseCase.createEmployee(request, currentCompanyId());
    }

    @PutMapping("/employees/{id}")
    public EmployeeResponse updateEmployee(@PathVariable Long id, @Valid @RequestBody EmployeeRequest request) {
        return payrollUseCase.updateEmployee(id, request, currentCompanyId());
    }

    /** Vincula la ficha con el usuario del trabajador para que vea sus liquidaciones; userId null desvincula. */
    @PutMapping("/employees/{id}/user")
    public EmployeeResponse linkUser(@PathVariable Long id, @RequestBody LinkUserRequest request) {
        return payrollUseCase.linkUser(id, request.userId(), currentCompanyId());
    }

    public record LinkUserRequest(String userId) {
    }

    /** Usuarios que se pueden vincular a una ficha; RR.HH. no tiene acceso a la administración de usuarios. */
    @GetMapping("/linkable-users")
    public List<PayrollUseCase.LinkableUser> linkableUsers() {
        return payrollUseCase.listLinkableUsers(currentCompanyId());
    }

    @PostMapping("/employees/{id}/deactivate")
    public EmployeeResponse deactivateEmployee(@PathVariable Long id) {
        return payrollUseCase.deactivateEmployee(id, currentCompanyId());
    }

    // ---- Períodos
    @GetMapping("/periods")
    public List<PayrollPeriodResponse> periods() {
        return payrollUseCase.listPeriods(currentCompanyId());
    }

    @PostMapping("/periods")
    public PayrollPeriodResponse openPeriod(@Valid @RequestBody PayrollPeriodRequest request) {
        return payrollUseCase.openPeriod(request, currentCompanyId());
    }

    @PostMapping("/periods/close")
    public PayrollPeriodResponse closePeriod(@Valid @RequestBody PayrollProcessRequest request) {
        return payrollUseCase.closePeriod(request, currentCompanyId());
    }

    // ---- Liquidaciones
    @PostMapping("/calculate")
    public List<PayslipResponse> calculatePayroll(@Valid @RequestBody PayrollProcessRequest request) {
        return payrollUseCase.calculatePayrollForPeriod(request, currentCompanyId());
    }

    @GetMapping("/payslips")
    public List<PayslipResponse> periodPayslips(@RequestParam int year, @RequestParam int month) {
        return payrollUseCase.getPeriodPayslips(PayrollProcessRequest.builder().year(year).month(month).build(),
                currentCompanyId());
    }

    @GetMapping("/payslip/{id}/pdf")
    public ResponseEntity<byte[]> payslipPdf(@PathVariable Long id) {
        byte[] pdf = payrollUseCase.payslipPdf(id, currentCompanyId());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"liquidacion_" + id + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    @PostMapping("/previred/export")
    public ResponseEntity<byte[]> exportPreviredFile(@Valid @RequestBody PayrollProcessRequest request) {
        byte[] fileContent = payrollUseCase.generatePreviredFile(request, currentCompanyId());
        String filename = String.format("previred_%d_%02d.txt", request.getYear(), request.getMonth());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(new MediaType("text", "plain", java.nio.charset.StandardCharsets.ISO_8859_1))
                .body(fileContent);
    }

    @GetMapping("/employee/payslips")
    public List<PayslipResponse> getEmployeePayslips(@RequestParam("employeeId") String employeeId) {
        return payrollUseCase.getEmployeePayslips(employeeId, currentCompanyId());
    }

    private static String currentCompanyId() {
        return com.casrusil.siierpai.shared.infrastructure.context.CompanyContext.requireCompanyId().getValue()
                .toString();
    }
}
