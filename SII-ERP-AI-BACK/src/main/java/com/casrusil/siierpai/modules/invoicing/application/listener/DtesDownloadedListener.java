package com.casrusil.siierpai.modules.invoicing.application.listener;

import com.casrusil.siierpai.modules.integration_sii.domain.event.DtesDownloadedEvent;
import com.casrusil.siierpai.modules.integration_sii.domain.model.RcvData;
import com.casrusil.siierpai.modules.invoicing.application.service.InvoiceProcessingErrorService;
import com.casrusil.siierpai.modules.invoicing.domain.exception.InvoiceAlreadyExistsException;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceProcessingError;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.CreateInvoiceUseCase;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.Collections;

/**
 * Listener de eventos para procesar DTEs descargados.
 * <p>
 * Escucha el evento `DtesDownloadedEvent` y procesa los XMLs descargados para
 * crear facturas.
 * </p>
 */
@Component
public class DtesDownloadedListener {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(DtesDownloadedListener.class);

    private final CreateInvoiceUseCase createInvoiceUseCase;
    private final InvoiceProcessingErrorService processingErrors;
    private final CompanyRepository companyRepository;

    public DtesDownloadedListener(CreateInvoiceUseCase createInvoiceUseCase,
            InvoiceProcessingErrorService processingErrors, CompanyRepository companyRepository) {
        this.createInvoiceUseCase = createInvoiceUseCase;
        this.processingErrors = processingErrors;
        this.companyRepository = companyRepository;
    }

    /**
     * Maneja el evento de DTEs descargados.
     *
     * @param event El evento que contiene la lista de XMLs descargados.
     */
    @Async
    @EventListener
    public void handle(DtesDownloadedEvent event) {
        // Run in company context to ensure isolation if needed by downstream services
        CompanyContext.runInCompanyContext(event.companyId(), () -> {
            // El receptor de una compra es la propia empresa: su RUT sale de la empresa del
            // evento. Antes quedaba nulo y la columna NOT NULL rechazaba TODOS los folios,
            // en silencio (B06).
            String ownRut = companyRepository.findById(event.companyId())
                    .map(Company::getRut)
                    .filter(rut -> rut != null && !rut.isBlank())
                    .orElse(null);
            int created = 0;
            int existing = 0;
            int failed = 0;
            for (RcvData data : event.rcvDataList()) {
                String reference = reference(data);
                try {
                    if (ownRut == null) {
                        throw new IllegalArgumentException("La empresa no tiene RUT registrado; complétalo en el "
                                + "perfil de la empresa y vuelve a sincronizar el RCV.");
                    }
                    Invoice invoice = mapToInvoice(event, data, ownRut);
                    createInvoiceUseCase.createInvoice(invoice);
                    created++;
                    processingErrors.resolveByReference(event.companyId(), InvoiceProcessingError.SOURCE_RCV_SYNC,
                            reference);
                } catch (InvoiceAlreadyExistsException e) {
                    // Volver a sincronizar un período trae los folios ya registrados: no es un error.
                    existing++;
                    processingErrors.resolveByReference(event.companyId(), InvoiceProcessingError.SOURCE_RCV_SYNC,
                            reference);
                } catch (Exception e) {
                    // B06: antes solo quedaba en el log. Ahora se guarda por empresa y se ve en
                    // GET /api/v1/invoices/processing-errors y en las alertas de auditoría.
                    failed++;
                    log.warn("RCV: no se pudo registrar {}: {}", reference, e.getMessage());
                    processingErrors.record(event.companyId(), InvoiceProcessingError.SOURCE_RCV_SYNC, reference, e);
                }
            }
            log.info("RCV de la empresa {}: {} documentos nuevos, {} ya registrados, {} con error",
                    event.companyId(), created, existing, failed);
        });
    }

    /** Documento legible y estable, para el usuario y para resolver el error al registrarlo. */
    static String reference(RcvData data) {
        return "Tipo " + data.tipoDte() + " folio " + data.folio() + " de " + data.rutEmisor();
    }

    private Invoice mapToInvoice(DtesDownloadedEvent event, RcvData data, String ownRut) {
        // Infer TransactionType: If we downloaded it, and it's from RCV, it's likely a
        // PURCHASE (Received)
        // unless specified otherwise. Defaulting to PURCHASE to align with Expense
        // Management.
        // TODO: Pass book type in DtesDownloadedEvent for accurate type.
        com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType transactionType = com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType.PURCHASE;

        if (data.tipoDte() == null || data.folio() == null) {
            throw new IllegalArgumentException("El documento del SII no trae tipo o folio.");
        }
        InvoiceType type;
        try {
            type = InvoiceType.fromCode(data.tipoDte());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Tipo de documento " + data.tipoDte() + " no soportado.", e);
        }

        return Invoice.create(
                event.companyId(),
                type,
                data.folio(),
                data.rutEmisor(),
                ownRut, // Compra: el receptor es la empresa del evento
                data.razonSocialEmisor(), // BusinessName
                data.fechaEmision(),
                data.montoNeto(),
                data.montoIva(),
                data.montoTotal(),
                java.math.BigDecimal.ZERO, // Fixed Asset
                java.math.BigDecimal.ZERO, // Common Use VAT
                Invoice.ORIGIN_SII,
                transactionType,
                Collections.emptyList());
    }
}
