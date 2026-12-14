package com.casrusil.siierpai.modules.invoicing.application.listener;

import com.casrusil.siierpai.modules.integration_sii.domain.event.DtesDownloadedEvent;
import com.casrusil.siierpai.modules.integration_sii.domain.model.RcvBookType;
import com.casrusil.siierpai.modules.integration_sii.domain.model.RcvData;
import com.casrusil.siierpai.modules.invoicing.application.service.InvoiceProcessingErrorService;
import com.casrusil.siierpai.modules.invoicing.domain.exception.InvoiceAlreadyExistsException;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceProcessingError;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.CreateInvoiceUseCase;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Collections;

/**
 * Listener de eventos para procesar DTEs descargados.
 * <p>
 * Escucha el evento `DtesDownloadedEvent` y procesa los XMLs descargados para
 * crear facturas.
 * </p>
 * <p>
 * D9: el libro del RCV viene en el evento. Del libro de compras sale una COMPRA
 * (emisor = proveedor de la fila, receptor = la empresa); del de ventas, una VENTA
 * (emisor = la empresa, receptor = cliente de la fila). Antes todo se registraba como
 * compra: las ventas sumaban IVA crédito en vez de débito en el F29 y aparecían en el
 * libro de compras.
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
            // La propia empresa es el receptor de una compra y el emisor de una venta: su RUT
            // sale de la empresa del evento. Antes quedaba nulo y la columna NOT NULL
            // rechazaba TODOS los folios, en silencio (B06).
            String ownRut = companyRepository.findById(event.companyId())
                    .map(Company::getRut)
                    .filter(rut -> rut != null && !rut.isBlank())
                    .orElse(null);
            int created = 0;
            int existing = 0;
            int failed = 0;
            RcvBookType book = event.bookType();
            for (RcvData data : event.rcvDataList()) {
                String reference = reference(book, data);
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
            log.info("RCV ({}) de la empresa {}: {} documentos nuevos, {} ya registrados, {} con error",
                    book, event.companyId(), created, existing, failed);
        });
    }

    /**
     * Documento legible y estable, para el usuario y para resolver el error al registrarlo.
     * Una compra se nombra por su emisor (como antes de D9, para que los errores ya guardados
     * se sigan resolviendo); una venta, por su cliente, porque el emisor es la empresa.
     */
    static String reference(RcvBookType book, RcvData data) {
        if (book == RcvBookType.VENTA) {
            return "Venta tipo " + data.tipoDte() + " folio " + data.folio() + " a " + data.rutEmisor();
        }
        return "Tipo " + data.tipoDte() + " folio " + data.folio() + " de " + data.rutEmisor();
    }

    private Invoice mapToInvoice(DtesDownloadedEvent event, RcvData data, String ownRut) {
        if (data.tipoDte() == null || data.folio() == null) {
            throw new IllegalArgumentException("El documento del SII no trae tipo o folio.");
        }
        InvoiceType type;
        try {
            type = InvoiceType.fromCode(data.tipoDte());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Tipo de documento " + data.tipoDte() + " no soportado.", e);
        }

        // En los dos libros la fila trae el RUT y la razón social de la contraparte.
        String counterpartRut = data.rutEmisor();
        String counterpartName = data.razonSocialEmisor();
        boolean sale = event.bookType() == RcvBookType.VENTA;
        if (sale && (isBlank(counterpartRut) || sameRut(counterpartRut, ownRut))) {
            // Sin el RUT del cliente la venta quedaría con la empresa como receptor de su
            // propia factura: se deja como error visible en vez de inventar un receptor.
            throw new IllegalArgumentException("El RCV de ventas no trae el RUT del cliente del folio "
                    + data.folio() + ".");
        }

        Invoice invoice = Invoice.create(
                event.companyId(),
                type,
                data.folio(),
                sale ? ownRut : counterpartRut, // emisor
                sale ? counterpartRut : ownRut, // receptor
                counterpartName, // razón social de la contraparte, como en la importación del CSV
                data.fechaEmision(),
                data.montoNeto(),
                data.montoIva(),
                data.montoTotal(),
                BigDecimal.ZERO, // Fixed Asset
                BigDecimal.ZERO, // Common Use VAT
                Invoice.ORIGIN_SII,
                sale ? TransactionType.SALE : TransactionType.PURCHASE,
                Collections.emptyList());
        // En una venta el receptor es el cliente: el libro de ventas y el asiento lo leen
        // de receiverName (igual que InvoiceImportController).
        if (sale && !isBlank(counterpartName)) {
            invoice = invoice.withReceiverName(counterpartName.trim());
        }
        return invoice;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static boolean sameRut(String a, String b) {
        return normalizeRut(a).equals(normalizeRut(b));
    }

    private static String normalizeRut(String rut) {
        return rut == null ? "" : rut.replace(".", "").replace(" ", "").trim().toUpperCase();
    }
}
