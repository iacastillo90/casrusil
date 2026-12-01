package com.casrusil.siierpai.modules.annual_close.infrastructure.web;

import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;

import com.casrusil.siierpai.modules.annual_close.application.service.AnnualCloseUseCase;
import com.casrusil.siierpai.modules.annual_close.domain.dto.AnnualCloseResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/annual-close")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT')")
public class AnnualCloseController {

    private final AnnualCloseUseCase annualCloseUseCase;
    private final com.casrusil.siierpai.modules.annual_close.domain.port.CompanyTaxProfileRepositoryPort taxProfileRepository;

    public record TaxProfileRequest(
            com.casrusil.siierpai.modules.annual_close.domain.model.TaxRegime regime,
            java.math.BigDecimal ppmRate) {
    }

    /** Perfil tributario de la empresa activa (404 si no existe). */
    @org.springframework.web.bind.annotation.GetMapping("/tax-profile")
    public ResponseEntity<com.casrusil.siierpai.modules.annual_close.domain.model.CompanyTaxProfile> getTaxProfile() {
        String companyId = CompanyContext.requireCompanyId().value().toString();
        return taxProfileRepository.findByCompanyId(companyId)
                .map(ResponseEntity::ok)
                .orElseThrow(() -> new com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException(
                        "La empresa no tiene perfil tributario"));
    }

    /**
     * Crea o actualiza el perfil tributario (régimen y tasa PPM como fracción,
     * p. ej. 0.0025 = 0,25%). Sin él, el F22 responde 422.
     */
    @org.springframework.web.bind.annotation.PutMapping("/tax-profile")
    public ResponseEntity<com.casrusil.siierpai.modules.annual_close.domain.model.CompanyTaxProfile> saveTaxProfile(
            @org.springframework.web.bind.annotation.RequestBody TaxProfileRequest request) {
        if (request == null || request.regime() == null) {
            throw new IllegalArgumentException("El régimen tributario es obligatorio");
        }
        java.math.BigDecimal ppm = request.ppmRate() == null ? java.math.BigDecimal.ZERO : request.ppmRate();
        if (ppm.signum() < 0 || ppm.compareTo(java.math.BigDecimal.ONE) >= 0) {
            throw new IllegalArgumentException("La tasa PPM va como fracción entre 0 y 1 (0.0025 = 0,25%)");
        }
        String companyId = CompanyContext.requireCompanyId().value().toString();
        return ResponseEntity.ok(taxProfileRepository.save(
                com.casrusil.siierpai.modules.annual_close.domain.model.CompanyTaxProfile.builder()
                        .companyId(companyId)
                        .regime(request.regime())
                        .ppmRate(ppm)
                        .build()));
    }

    @PostMapping("/f22/calculate/{fiscalYear}")
    public ResponseEntity<AnnualCloseResponse> calculateF22(
            @PathVariable int fiscalYear) {
        // Empresa del usuario autenticado (JWT). Nunca se acepta desde la petición.
        String companyId = CompanyContext.requireCompanyId().value().toString();
        return ResponseEntity.ok(annualCloseUseCase.calculateAnnualTaxes(fiscalYear, companyId));
    }
}
