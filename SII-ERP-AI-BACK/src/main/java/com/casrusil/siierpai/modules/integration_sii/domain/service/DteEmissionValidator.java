package com.casrusil.siierpai.modules.integration_sii.domain.service;

import com.casrusil.siierpai.modules.integration_sii.domain.exception.DteEmissionValidationException;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import org.springframework.stereotype.Component;

import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import java.util.ArrayList;
import java.util.List;

/**
 * Valida que existan los datos que el esquema del SII exige antes de firmar.
 *
 * <p>
 * Fuente de los requerimientos: {@code DTE_v10.xsd} (SII), bloques
 * {@code Emisor} y {@code Receptor}:
 * </p>
 * <ul>
 * <li>Emisor: RUTEmisor, RznSoc, GiroEmis y Acteco.</li>
 * <li>Receptor: RUTRecep y RznSocRecep.</li>
 * </ul>
 *
 * <p>
 * Falla antes de construir el TED/XML y antes de tomar el certificado, para no
 * dejar una firma a medias ni consumir un folio.
 * </p>
 */
@Component
public class DteEmissionValidator {

    private final CompanyRepository companyRepository;

    public DteEmissionValidator(CompanyRepository companyRepository) {
        this.companyRepository = companyRepository;
    }

    public void validate(Invoice invoice) {
        List<String> missing = new ArrayList<>();
        boolean boleta = invoice.getType() != null && invoice.getType().isBoleta();

        if (invoice.getFolio() == null) {
            missing.add("folio");
        }
        if (blank(invoice.getIssuerRut())) {
            missing.add("RUT del emisor");
        }
        // En boletas el receptor es opcional (RUT genérico 66666666-6).
        if (!boleta) {
            if (blank(invoice.getReceiverRut())) {
                missing.add("RUT del receptor");
            }
            if (blank(invoice.getReceiverName())) {
                missing.add("razón social del receptor");
            }
        }
        missing.addAll(missingIssuerData(invoice.getCompanyId(), invoice.getType(), false));

        if (!missing.isEmpty()) {
            throw new DteEmissionValidationException(missing);
        }
    }

    /**
     * Revisa el perfil del emisor antes de reservar un folio: si falta un
     * dato, el folio no debe consumirse.
     */
    public void validateIssuer(CompanyId companyId, InvoiceType type) {
        List<String> missing = missingIssuerData(companyId, type, true);
        if (!missing.isEmpty()) {
            throw new DteEmissionValidationException(missing);
        }
    }

    private List<String> missingIssuerData(CompanyId companyId, InvoiceType type, boolean checkRut) {
        List<String> missing = new ArrayList<>();
        Company company = companyRepository.findById(companyId).orElse(null);
        if (company == null) {
            missing.add("perfil de empresa del emisor");
            return missing;
        }
        if (checkRut && blank(company.getRut())) {
            missing.add("RUT del emisor");
        }
        if (blank(company.getRazonSocial())) {
            missing.add("razón social del emisor");
        }
        if (blank(company.getGiro())) {
            missing.add("giro del emisor");
        }
        // Acteco es obligatorio en el XSD de DTE; el formato de boletas no lo usa.
        if ((type == null || !type.isBoleta()) && blank(company.getActeco())) {
            missing.add("acteco del emisor");
        }
        return missing;
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
