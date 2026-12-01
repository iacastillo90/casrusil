package com.casrusil.siierpai.modules.sso.infrastructure.web;

import jakarta.validation.Valid;

import com.casrusil.siierpai.modules.sso.application.service.CompanyManagementService;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.infrastructure.web.dto.CompanyUserResponse;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Controlador REST para gestión del perfil de empresa.
 * 
 * <p>
 * Permite a los administradores actualizar la información de su propia empresa.
 * 
 * <h2>Endpoints:</h2>
 * <ul>
 * <li>{@code PUT /api/v1/companies/me}: Actualizar perfil de la empresa
 * actual.</li>
 * </ul>
 * 
 * @see CompanyManagementService
 * @since 1.0
 */
@RestController
@RequestMapping("/api/v1/company")
@PreAuthorize("hasRole('ADMIN')")
public class CompanyController {

    private final CompanyManagementService companyService;
    private final com.casrusil.siierpai.modules.sso.application.service.SsoUserManagementService userService;

    public CompanyController(CompanyManagementService companyService,
            com.casrusil.siierpai.modules.sso.application.service.SsoUserManagementService userService) {
        this.companyService = companyService;
        this.userService = userService;
    }

    @PutMapping("/profile")
    public ResponseEntity<Company> updateProfile(@Valid @RequestBody UpdateCompanyRequest request) {
        CompanyId companyId = CompanyContext.getCompanyId();
        if (companyId == null) {
            return ResponseEntity.status(403).build();
        }
        Company updatedCompany = companyService.updateCompany(
                companyId,
                request.razonSocial(),
                request.email(),
                request.commercialAddress(),
                request.website(),
                request.phoneNumber(),
                request.logoUrl(),
                request.giro(),
                request.acteco(),
                request.comuna());
        return ResponseEntity.ok(updatedCompany);
    }

    @GetMapping("/profile")
    public ResponseEntity<Company> getProfile() {
        CompanyId companyId = CompanyContext.getCompanyId();
        if (companyId == null) {
            return ResponseEntity.status(403).build();
        }
        Company company = companyService.getCompany(companyId);
        return ResponseEntity.ok(company);
    }

    @GetMapping("/users")
    public ResponseEntity<java.util.List<CompanyUserResponse>> getUsers() {
        CompanyId companyId = CompanyContext.getCompanyId();
        if (companyId == null) {
            return ResponseEntity.status(403).build();
        }
        // C6: nunca la entidad User (trae passwordHash), solo el DTO.
        return ResponseEntity.ok(userService.getMembers(companyId).stream()
                .map(m -> CompanyUserResponse.from(m.user(), m.membership()))
                .toList());
    }

    public record UpdateCompanyRequest(String razonSocial, String email, String commercialAddress, String website,
            String phoneNumber, String logoUrl, String giro, String acteco, String comuna) {
    }
}
