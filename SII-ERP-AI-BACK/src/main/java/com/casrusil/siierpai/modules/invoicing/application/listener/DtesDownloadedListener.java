package com.casrusil.siierpai.modules.invoicing.application.listener;

import com.casrusil.siierpai.modules.integration_sii.domain.event.DtesDownloadedEvent;
import com.casrusil.siierpai.modules.integration_sii.domain.model.RcvData;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.CreateInvoiceUseCase;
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
    private final com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository companyRepository;

    public DtesDownloadedListener(CreateInvoiceUseCase createInvoiceUseCase,
            com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository companyRepository) {
        this.createInvoiceUseCase = createInvoiceUseCase;
        this.companyRepository = companyRepository;
    }

    /**
     * Guarda los documentos del Registro de Compras y Ventas descargado del SII.
     *
     * <p>
     * Del registro de compras la empresa es la receptora; del de ventas, la emisora y el RUT
     * que trae el registro es el del cliente. Antes todo se guardaba como compra, así que las
     * ventas descargadas terminaban como crédito fiscal en vez de débito.
     */
    @Async
    @EventListener
    public void handle(DtesDownloadedEvent event) {
        CompanyContext.runInCompanyContext(event.companyId(), () -> {
            String companyRut = companyRepository.findById(event.companyId())
                    .map(com.casrusil.siierpai.modules.sso.domain.model.Company::getRut)
                    .orElse(null);
            int saved = 0;
            int skipped = 0;
            for (RcvData data : event.rcvDataList()) {
                try {
                    createInvoiceUseCase.createInvoice(mapToInvoice(event, data, companyRut));
                    saved++;
                } catch (com.casrusil.siierpai.modules.invoicing.domain.exception.InvoiceAlreadyExistsException e) {
                    skipped++;
                } catch (Exception e) {
                    log.error("No se pudo guardar el documento {} folio {} del RCV: {}", data.tipoDte(),
                            data.folio(), e.getMessage());
                }
            }
            log.info("RCV de {}: {} documentos nuevos, {} ya estaban", event.purchases() ? "compras" : "ventas",
                    saved, skipped);
        });
    }

    Invoice mapToInvoice(DtesDownloadedEvent event, RcvData data, String companyRut) {
        boolean purchase = event.purchases();
        return Invoice.create(
                event.companyId(),
                InvoiceType.fromCode(data.tipoDte()),
                data.folio(),
                purchase ? data.rutEmisor() : companyRut,
                purchase ? companyRut : data.rutEmisor(),
                data.razonSocialEmisor(),
                data.fechaEmision(),
                data.montoNeto(),
                data.montoIva(),
                data.montoTotal(),
                java.math.BigDecimal.ZERO,
                java.math.BigDecimal.ZERO,
                Invoice.ORIGIN_SII,
                purchase ? com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType.PURCHASE
                        : com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType.SALE,
                Collections.emptyList());
    }
}
