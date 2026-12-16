package com.casrusil.siierpai.modules.compliance.infrastructure.web;

import com.casrusil.siierpai.modules.compliance.application.service.CompanyTaxSettingsService;
import com.casrusil.siierpai.modules.compliance.domain.model.CompanyTaxSettings;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

/** Régimen tributario y tasa de PPM con que se calcula el F29 de la empresa. */
@RestController
@RequestMapping("/api/v1/accounting/tax-settings")
@PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT')")
public class CompanyTaxSettingsController {

    private final CompanyTaxSettingsService service;

    public CompanyTaxSettingsController(CompanyTaxSettingsService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<CompanyTaxSettings> get() {
        return ResponseEntity.ok(service.get(CompanyContext.requireCompanyId()));
    }

    @PutMapping
    public ResponseEntity<CompanyTaxSettings> update(@RequestBody UpdateTaxSettingsRequest request) {
        return ResponseEntity.ok(service.update(CompanyContext.requireCompanyId(), request.regime(), request.ppmRate()));
    }

    public record UpdateTaxSettingsRequest(String regime, BigDecimal ppmRate) {
    }
}
