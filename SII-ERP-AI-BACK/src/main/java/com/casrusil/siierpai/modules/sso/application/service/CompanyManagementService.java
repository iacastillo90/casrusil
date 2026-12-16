package com.casrusil.siierpai.modules.sso.application.service;

import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.port.in.ManageCompanyUseCase;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.shared.domain.event.EventPublisher;
import com.casrusil.siierpai.shared.domain.exception.DomainException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Servicio de aplicación para la gestión administrativa de empresas.
 * 
 * <p>
 * Implementa los casos de uso para crear, actualizar y gestionar el estado
 * (activación/desactivación) de las empresas en el sistema multi-tenant.
 * 
 * <h2>Operaciones:</h2>
 * <ul>
 * <li>Registro de nuevas empresas (validando unicidad de RUT).</li>
 * <li>Actualización de perfil corporativo.</li>
 * <li>Control de ciclo de vida (activar/desactivar acceso).</li>
 * </ul>
 * 
 * @see ManageCompanyUseCase
 * @see Company
 * @since 1.0
 */
@Service
public class CompanyManagementService implements ManageCompanyUseCase {

    private final EventPublisher eventPublisher;
    private final CompanyRepository companyRepository;

    public CompanyManagementService(CompanyRepository companyRepository, EventPublisher eventPublisher) {
        this.companyRepository = companyRepository;
        this.eventPublisher = eventPublisher;
    }

    @Override
    @Transactional
    public Company registerCompany(String rut, String razonSocial, String email) {
        if (!com.casrusil.siierpai.shared.domain.valueobject.Rut.isValid(rut)) {
            throw new com.casrusil.siierpai.shared.domain.exception.BusinessValidationException(
                    "El RUT " + rut + " no es válido (revisa el dígito verificador).");
        }
        // Se guarda siempre en formato canónico (76123456-0), así "76.123.456-0" y
        // "76123456-0" no pueden registrarse como dos empresas distintas.
        String canonicalRut = com.casrusil.siierpai.shared.domain.valueobject.Rut.format(rut);
        if (companyRepository.findByRut(canonicalRut).isPresent()) {
            throw new DomainException("Ya existe una empresa registrada con el RUT " + canonicalRut) {
            };
        }
        Company company = Company.create(canonicalRut, razonSocial, email);
        Company savedCompany = companyRepository.save(company);

        // Publish event to trigger account seeding and other side effects
        eventPublisher.publish(new com.casrusil.siierpai.modules.sso.domain.event.CompanyCreatedEvent(savedCompany));

        return savedCompany;
    }

    @Override
    @Transactional
    public Company updateCompany(CompanyId id, String razonSocial, String email, String commercialAddress,
            String website, String phoneNumber, String logoUrl) {
        Company company = companyRepository.findById(id)
                .orElseThrow(() -> new DomainException("Company not found") {
                });
        company.updateProfile(razonSocial, email, commercialAddress, website, phoneNumber, logoUrl);
        return companyRepository.save(company);
    }

    @Override
    public Company getCompany(CompanyId id) {
        return companyRepository.findById(id)
                .orElseThrow(() -> new DomainException("Company not found") {
                });
    }

    @Override
    @Transactional
    public void activateCompany(CompanyId id) {
        Company company = companyRepository.findById(id)
                .orElseThrow(() -> new DomainException("Company not found") {
                });
        company.activate();
        companyRepository.save(company);
    }

    @Override
    @Transactional
    public void deactivateCompany(CompanyId id) {
        Company company = companyRepository.findById(id)
                .orElseThrow(() -> new DomainException("Company not found") {
                });
        company.deactivate();
        companyRepository.save(company);
    }
}
