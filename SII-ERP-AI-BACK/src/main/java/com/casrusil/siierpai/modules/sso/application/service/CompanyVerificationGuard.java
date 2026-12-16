package com.casrusil.siierpai.modules.sso.application.service;

import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Bloquea las acciones tributarias sensibles (subir certificado, firmar y enviar DTE, consultar
 * al SII) mientras la empresa no esté verificada.
 *
 * <p>El registro es público y solo exige un RUT válido y la declaración de facultades. Antes de
 * firmar o consultar al SII en nombre de un RUT, un administrador de la plataforma revisa los
 * antecedentes (correo, representante legal) y aprueba la empresa. Con
 * {@code app.company.require-verification=false} (desarrollo y pruebas) no se exige.</p>
 */
@Component
public class CompanyVerificationGuard {

    private final CompanyRepository companyRepository;
    private final boolean required;

    public CompanyVerificationGuard(CompanyRepository companyRepository,
            @Value("${app.company.require-verification:true}") boolean required) {
        this.companyRepository = companyRepository;
        this.required = required;
    }

    /**
     * @param action lo que se intenta hacer, para el mensaje (por ejemplo "firmar documentos")
     * @throws IllegalStateException (409) si la empresa no está verificada
     */
    public void requireVerified(CompanyId companyId, String action) {
        if (!required) {
            return;
        }
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new IllegalStateException("Empresa no encontrada"));
        if (!company.isVerified()) {
            throw new IllegalStateException("La empresa aún no está verificada: para " + action
                    + " un administrador de la plataforma debe aprobarla primero.");
        }
    }
}
