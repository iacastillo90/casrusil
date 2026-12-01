package com.casrusil.siierpai.modules.integration_sii.domain.service;

import com.casrusil.siierpai.modules.integration_sii.domain.model.DteEmission;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteExtras;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.barcode.Pdf417Generator;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.infrastructure.pdf.DtePdfData;
import com.casrusil.siierpai.modules.invoicing.infrastructure.pdf.InvoicePdfGenerator;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;

/**
 * PDF (representación impresa) de un documento propio con su timbre PDF417.
 *
 * <p>
 * El código PDF417 se genera desde el mismo TED guardado al emitir, no desde
 * uno nuevo, para que el PDF coincida con el XML enviado al SII.
 * </p>
 */
@Service
public class DtePdfService {

    private final DteDocumentService dteDocumentService;
    private final Pdf417Generator pdf417Generator;
    private final InvoicePdfGenerator invoicePdfGenerator;
    private final CompanyRepository companyRepository;

    @Value("${sii.resolucion.fecha:}")
    private String resolucionFecha;

    @Value("${sii.resolucion.numero:}")
    private String resolucionNumero;

    public DtePdfService(DteDocumentService dteDocumentService, Pdf417Generator pdf417Generator,
            InvoicePdfGenerator invoicePdfGenerator, CompanyRepository companyRepository) {
        this.dteDocumentService = dteDocumentService;
        this.pdf417Generator = pdf417Generator;
        this.invoicePdfGenerator = invoicePdfGenerator;
        this.companyRepository = companyRepository;
    }

    public byte[] render(Invoice invoice) {
        DteEmission document = dteDocumentService.ensureDocument(invoice);
        DteExtras extras = document.extras() != null ? document.extras() : DteExtras.empty();
        Company company = companyRepository.findById(invoice.getCompanyId()).orElse(null);

        DtePdfData.Emisor emisor = company == null ? null
                : new DtePdfData.Emisor(company.getRazonSocial(), company.getGiro(), company.getCommercialAddress(),
                        company.getComuna());
        byte[] tedImage = pdf417Generator.generatePdf417(document.tedXml());

        return invoicePdfGenerator.generatePdf(new DtePdfData(invoice, emisor, extras.giroReceptor(),
                extras.direccionReceptor(), extras.comunaReceptor(), extras.montoExento(),
                extras.referencias().stream()
                        .map(r -> new DtePdfData.Referencia(r.tpoDocRef(), r.folioRef(), r.fchRef(), r.codRef(),
                                r.razonRef()))
                        .toList(),
                extras.indTraslado(), resolucionTexto(), tedImage));
    }

    /** "Res. N° X de AAAA" solo si la resolución está configurada; nunca un valor de ejemplo. */
    private String resolucionTexto() {
        if (resolucionFecha == null || resolucionFecha.isBlank() || resolucionNumero == null
                || resolucionNumero.isBlank()) {
            return null;
        }
        try {
            return "Res. N° " + Integer.parseInt(resolucionNumero.trim()) + " de "
                    + LocalDate.parse(resolucionFecha.trim()).getYear();
        } catch (RuntimeException e) {
            return null;
        }
    }
}
