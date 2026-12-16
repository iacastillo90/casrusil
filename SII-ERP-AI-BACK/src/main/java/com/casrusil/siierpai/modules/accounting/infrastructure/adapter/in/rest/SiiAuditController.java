package com.casrusil.siierpai.modules.accounting.infrastructure.adapter.in.rest;

import com.casrusil.siierpai.modules.accounting.application.service.SiiAuditorService;
import com.casrusil.siierpai.modules.accounting.domain.dto.SiiAuditReportDTO;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/accounting/audit")
@PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT','AUDITOR')")
public class SiiAuditController {

    private final SiiAuditorService siiAuditorService;

    public SiiAuditController(SiiAuditorService siiAuditorService) {
        this.siiAuditorService = siiAuditorService;
    }

    @GetMapping("/sii-mirror")
    public ResponseEntity<SiiAuditReportDTO> getSiiMirrorReport(
            @RequestParam int month,
            @RequestParam int year) {
        CompanyId companyId = CompanyContext.requireCompanyId();
        return ResponseEntity.ok(siiAuditorService.compareWithSii(companyId, month, year));
    }

    // La sincronización con el SII vive en POST /api/v1/sii/sync (SiiStatusController). Aquí había
    // un POST /sii-sync que respondía 200 sin hacer nada; se quitó para no dar falsa confirmación.
}
