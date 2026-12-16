package com.casrusil.siierpai.modules.fees.infrastructure.adapter.in.rest;

import com.casrusil.siierpai.modules.fees.application.service.FeeReceiptService;
import com.casrusil.siierpai.modules.fees.domain.model.FeeReceipt;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/fees")
@PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT')")
public class FeeImportController {

    private final FeeReceiptService feeReceiptService;

    public FeeImportController(FeeReceiptService feeReceiptService) {
        this.feeReceiptService = feeReceiptService;
    }

    /** Boletas de honorarios recibidas de un año (por defecto, el año en curso). */
    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT','AUDITOR')")
    public List<FeeResponse> listFees(@RequestParam(value = "year", required = false) Integer year) {
        // La empresa sale del JWT (CompanyContext), nunca de un parámetro del cliente.
        CompanyId companyId = CompanyContext.requireCompanyId();
        int effectiveYear = year != null ? year : Year.now().getValue();
        if (effectiveYear < 2000 || effectiveYear > 2100) {
            throw new IllegalArgumentException("Año inválido: " + year);
        }
        return feeReceiptService.listByYear(companyId, effectiveYear).stream().map(FeeResponse::from).toList();
    }

    @PostMapping("/import")
    public ResponseEntity<FeeReceiptService.ImportResult> importFees(
            @RequestParam("file") MultipartFile file) throws IOException {
        CompanyId companyId = CompanyContext.requireCompanyId();

        if (file.isEmpty()) {
            return ResponseEntity.badRequest().body(new FeeReceiptService.ImportResult(0, 0, "El archivo está vacío"));
        }
        return ResponseEntity.ok(feeReceiptService.importFromCsv(file.getInputStream(), companyId));
    }

    public record FeeResponse(UUID id, Long folio, String issuerRut, String issuerName, LocalDate issueDate,
            BigDecimal grossAmount, BigDecimal retentionAmount, BigDecimal netAmount, String status) {

        static FeeResponse from(FeeReceipt r) {
            return new FeeResponse(r.getId(), r.getFolio(), r.getIssuerRut(), r.getIssuerName(), r.getIssueDate(),
                    r.getGrossAmount(), r.getRetentionAmount(), r.getNetAmount(), r.getStatus().name());
        }
    }
}
