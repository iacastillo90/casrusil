package com.casrusil.siierpai.modules.payroll.infrastructure.web;

import com.casrusil.siierpai.modules.payroll.application.service.PayrollUseCase;
import com.casrusil.siierpai.modules.payroll.domain.dto.PayslipResponse;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import com.casrusil.siierpai.shared.infrastructure.context.UserContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Autoservicio: cada usuario ve solo las liquidaciones de los períodos cerrados de la ficha de
 * trabajador vinculada a su usuario. La empresa y el usuario salen del JWT, nunca del cliente.
 */
@RestController
@RequestMapping("/api/v1/payroll/me")
@PreAuthorize("isAuthenticated()")
public class MyPayslipsController {

    private final PayrollUseCase payrollUseCase;

    public MyPayslipsController(PayrollUseCase payrollUseCase) {
        this.payrollUseCase = payrollUseCase;
    }

    @GetMapping("/payslips")
    public List<PayslipResponse> myPayslips() {
        return payrollUseCase.myPayslips(userId(), companyId());
    }

    @GetMapping("/payslips/{id}/pdf")
    public ResponseEntity<byte[]> myPayslipPdf(@PathVariable Long id) {
        byte[] pdf = payrollUseCase.myPayslipPdf(id, userId(), companyId());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"liquidacion_" + id + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    private static String userId() {
        return UserContext.requireAuthenticatedUserId().getValue().toString();
    }

    private static String companyId() {
        return CompanyContext.requireCompanyId().getValue().toString();
    }
}
