package com.casrusil.siierpai.modules.fixed_assets.infrastructure.adapter.in.rest;

import jakarta.validation.Valid;

import com.casrusil.siierpai.modules.fixed_assets.application.service.FixedAssetServiceImpl;
import com.casrusil.siierpai.modules.fixed_assets.domain.model.FixedAsset;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/fixed-assets")
@PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT')")
public class FixedAssetController {

    private final FixedAssetServiceImpl service;

    public FixedAssetController(FixedAssetServiceImpl service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<FixedAsset> registerAsset(@Valid @RequestBody RegisterAssetReq req) {
        return ResponseEntity.ok(service.registerAsset(CompanyContext.requireCompanyId(), req.name(), req.category(),
                req.purchaseValue(), req.purchaseDate(), req.usefulLifeMonths(), req.depreciationMethod()));
    }

    /** Vida útil normal por tipo de bien (tabla del SII) para el formulario de registro. */
    @GetMapping("/useful-life-table")
    public ResponseEntity<java.util.Map<String, Integer>> usefulLifeTable() {
        return ResponseEntity.ok(new java.util.TreeMap<>(FixedAsset.SII_USEFUL_LIFE_MONTHS));
    }

    @GetMapping
    public ResponseEntity<List<FixedAsset>> getAssets() {
        return ResponseEntity.ok(service.getAssets(CompanyContext.requireCompanyId()));
    }

    /**
     * Deprecia el mes indicado (YYYY-MM; por defecto el mes en curso) y registra su asiento.
     * Repetir el mismo mes responde 409 sin depreciar de nuevo.
     */
    @PostMapping("/run-depreciation")
    public ResponseEntity<FixedAssetServiceImpl.DepreciationRunResult> runDepreciation(
            @RequestParam(required = false) String period) {
        CompanyId companyId = CompanyContext.requireCompanyId();
        if (period == null || period.isBlank()) {
            return ResponseEntity.ok(service.runMonthlyDepreciation(companyId));
        }
        java.time.YearMonth yearMonth;
        try {
            yearMonth = java.time.YearMonth.parse(period.trim());
        } catch (java.time.format.DateTimeParseException ex) {
            throw new IllegalArgumentException("El período debe tener el formato AAAA-MM.");
        }
        return ResponseEntity.ok(service.runMonthlyDepreciation(companyId, yearMonth));
    }

    public record RegisterAssetReq(String name, String category, BigDecimal purchaseValue, LocalDate purchaseDate,
            Integer usefulLifeMonths, String depreciationMethod) {}
}