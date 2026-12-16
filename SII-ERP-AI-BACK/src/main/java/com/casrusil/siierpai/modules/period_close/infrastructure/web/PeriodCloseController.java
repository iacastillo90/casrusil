package com.casrusil.siierpai.modules.period_close.infrastructure.web;

import jakarta.validation.Valid;

import com.casrusil.siierpai.modules.period_close.application.service.PeriodCloseUseCase;
import com.casrusil.siierpai.modules.period_close.domain.dto.PeriodAuditResponse;
import com.casrusil.siierpai.modules.period_close.domain.dto.PeriodCloseRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/period-close")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT')")
public class PeriodCloseController {

    private final PeriodCloseUseCase periodCloseUseCase;

    @PostMapping("/audit")
    public ResponseEntity<PeriodAuditResponse> auditPeriod(
            @Valid @RequestBody PeriodCloseRequest request) {
        String companyId = currentCompanyId();
        return ResponseEntity.ok(periodCloseUseCase.auditPeriod(request, companyId));
    }

    @PostMapping("/execute")
    public ResponseEntity<Void> executeClose(
            @Valid @RequestBody PeriodCloseRequest request) {
        String companyId = currentCompanyId();
        periodCloseUseCase.executeClose(request, companyId);
        return ResponseEntity.noContent().build();
    }

    /** La empresa sale del JWT (CompanyContext), nunca de un header del cliente. */
    private static String currentCompanyId() {
        return com.casrusil.siierpai.shared.infrastructure.context.CompanyContext.requireCompanyId().getValue().toString();
    }
}
