package com.casrusil.siierpai.modules.payroll.infrastructure.web;

import jakarta.validation.Valid;

import com.casrusil.siierpai.modules.payroll.application.service.PayrollUseCase;
import com.casrusil.siierpai.modules.payroll.domain.dto.PayrollProcessRequest;
import com.casrusil.siierpai.modules.payroll.domain.dto.PayslipResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/payroll")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN','HR')")
public class PayrollController {

    private final PayrollUseCase payrollUseCase;

    @PostMapping("/calculate")
    public ResponseEntity<List<PayslipResponse>> calculatePayroll(
            @Valid @RequestBody PayrollProcessRequest request) {
        String companyId = currentCompanyId();
        return ResponseEntity.ok(payrollUseCase.calculatePayrollForPeriod(request, companyId));
    }

    @PostMapping("/previred/export")
    public ResponseEntity<byte[]> exportPreviredFile(
            @Valid @RequestBody PayrollProcessRequest request) {
        String companyId = currentCompanyId();
            
        byte[] fileContent = payrollUseCase.generatePreviredFile(request, companyId);
        
        String filename = String.format("previred_%s_%s.txt", request.getYear(), request.getMonth());
        
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.TEXT_PLAIN)
                .body(fileContent);
    }

    @GetMapping("/employee/payslips")
    public ResponseEntity<List<PayslipResponse>> getMyPayslips(
            @RequestParam("employeeId") String employeeId) {
        // Solo liquidaciones de la empresa del JWT: antes cualquier ADMIN/HR podía leer
        // las de un trabajador de otra empresa pasando su id en un header.
        return ResponseEntity.ok(payrollUseCase.getEmployeePayslips(employeeId, currentCompanyId()));
    }

    /** La empresa sale del JWT (CompanyContext), nunca de un header del cliente. */
    private static String currentCompanyId() {
        return com.casrusil.siierpai.shared.infrastructure.context.CompanyContext.requireCompanyId().getValue().toString();
    }
}
