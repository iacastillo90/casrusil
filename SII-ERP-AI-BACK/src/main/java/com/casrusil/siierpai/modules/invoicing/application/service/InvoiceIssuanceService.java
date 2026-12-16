package com.casrusil.siierpai.modules.invoicing.application.service;

import com.casrusil.siierpai.modules.integration_sii.domain.port.out.CafRepository;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceLine;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.CreateInvoiceUseCase;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Emisión de facturas de venta desde la aplicación.
 *
 * <ul>
 * <li>Si no viene folio, sale del CAF autorizado por el SII para ese tipo de documento (nunca
 * "máximo + 1" sin CAF). Si no hay folios disponibles, responde 409.</li>
 * <li>Si no vienen RUT ni razón social del emisor, se toman de la empresa.</li>
 * <li>Si la factura sale de un borrador, el borrador queda emitido en la misma transacción, y un
 * borrador ya emitido o descartado no se puede volver a emitir (409).</li>
 * </ul>
 */
@Service
public class InvoiceIssuanceService {

    /** Datos de la factura tal como llegan del formulario; folio y emisor son opcionales. */
    public record IssueCommand(InvoiceType type, Long folio, String issuerRut, String issuerName,
            String receiverRut, String receiverName, LocalDate date, BigDecimal netAmount, BigDecimal taxAmount,
            BigDecimal totalAmount, List<InvoiceLine> lines, UUID draftId) {
    }

    private final CreateInvoiceUseCase createInvoiceUseCase;
    private final InvoiceDraftService draftService;
    private final CafRepository cafRepository;
    private final InvoiceRepository invoiceRepository;
    private final CompanyRepository companyRepository;

    public InvoiceIssuanceService(CreateInvoiceUseCase createInvoiceUseCase, InvoiceDraftService draftService,
            CafRepository cafRepository, InvoiceRepository invoiceRepository, CompanyRepository companyRepository) {
        this.createInvoiceUseCase = createInvoiceUseCase;
        this.draftService = draftService;
        this.cafRepository = cafRepository;
        this.invoiceRepository = invoiceRepository;
        this.companyRepository = companyRepository;
    }

    @Transactional
    public Invoice issue(CompanyId companyId, IssueCommand command) {
        if (command.draftId() != null) {
            draftService.requireIssuable(companyId, command.draftId());
        }
        String issuerRut = command.issuerRut();
        String issuerName = command.issuerName();
        if (isBlank(issuerRut) || isBlank(issuerName)) {
            Company company = companyRepository.findById(companyId)
                    .orElseThrow(() -> new IllegalStateException("No se encontró la empresa emisora"));
            issuerRut = isBlank(issuerRut) ? normalizeRut(company.getRut()) : issuerRut;
            issuerName = isBlank(issuerName) ? company.getRazonSocial() : issuerName;
        }
        Long folio = command.folio() != null ? command.folio() : allocateFolio(companyId, command.type());
        String receiverRut = isBlank(command.receiverRut()) ? "66666666-6" : normalizeRut(command.receiverRut());

        Invoice invoice = Invoice.create(companyId, command.type(), folio, issuerRut, receiverRut,
                isBlank(command.receiverName()) ? issuerName : command.receiverName(),
                command.date(), command.netAmount(), command.taxAmount(), command.totalAmount(),
                BigDecimal.ZERO, BigDecimal.ZERO, Invoice.ORIGIN_MANUAL, TransactionType.SALE, command.lines());
        Invoice saved = createInvoiceUseCase.createInvoice(invoice);
        if (command.draftId() != null) {
            draftService.markIssued(companyId, command.draftId(), saved.getId());
        }
        return saved;
    }

    private Long allocateFolio(CompanyId companyId, InvoiceType type) {
        Long maxUsed = invoiceRepository.findMaxFolioByCompanyIdAndTypeCode(companyId, type.getCode());
        long minimum = (maxUsed == null ? 0L : maxUsed) + 1;
        return cafRepository.allocateNextFolio(companyId, String.valueOf(type.getCode()), minimum)
                .orElseThrow(() -> new IllegalStateException("No hay folios autorizados (CAF tipo " + type.getCode()
                        + ") disponibles: carga un CAF nuevo desde el SII antes de emitir"));
    }

    static String normalizeRut(String rut) {
        return rut == null ? null : rut.replace(".", "").replace(" ", "").toUpperCase();
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
