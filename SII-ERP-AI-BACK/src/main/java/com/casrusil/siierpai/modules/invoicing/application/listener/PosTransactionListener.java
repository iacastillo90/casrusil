package com.casrusil.siierpai.modules.invoicing.application.listener;

import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.CreateInvoiceUseCase;
import com.casrusil.siierpai.modules.pos.domain.event.PosTransactionCompletedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

@Component
public class PosTransactionListener {

    private static final Logger logger = LoggerFactory.getLogger(PosTransactionListener.class);
    private final CreateInvoiceUseCase createInvoiceUseCase;
    private final com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository invoiceRepository;
    private final com.casrusil.siierpai.modules.integration_sii.domain.port.out.CafRepository cafRepository;

    public PosTransactionListener(CreateInvoiceUseCase createInvoiceUseCase,
            com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository invoiceRepository,
            com.casrusil.siierpai.modules.integration_sii.domain.port.out.CafRepository cafRepository) {
        this.createInvoiceUseCase = createInvoiceUseCase;
        this.invoiceRepository = invoiceRepository;
        this.cafRepository = cafRepository;
    }

    @EventListener
    public void onPosTransactionCompleted(PosTransactionCompletedEvent event) {
        logger.info("Handling PosTransactionCompletedEvent for transaction: {}", event.getTransaction().getId());
        
        try {
            // Mapping POS Transaction to a Boleta Electrónica (DTE 39)
            BigDecimal totalAmount = event.getTransaction().getTotalAmount();
            BigDecimal netAmount = totalAmount.divide(new BigDecimal("1.19"), 0, RoundingMode.HALF_UP);
            BigDecimal vatAmount = totalAmount.subtract(netAmount);
            
            // El folio sale del CAF de boletas (tipo 39) autorizado por el SII, nunca de "máximo + 1":
            // un folio sin CAF no se puede timbrar ni informar.
            int tipo = InvoiceType.BOLETA_ELECTRONICA.getCode();
            Long maxUsed = invoiceRepository.findMaxFolioByCompanyIdAndTypeCode(
                event.getTransaction().getCompanyId(), tipo);
            long minimum = (maxUsed == null ? 0L : maxUsed) + 1;
            Long nextFolio = cafRepository.allocateNextFolio(
                event.getTransaction().getCompanyId(), String.valueOf(tipo), minimum)
                .orElseThrow(() -> new IllegalStateException(
                    "No hay folios de boleta (CAF tipo 39) disponibles: carga un CAF nuevo desde el SII"));

            Invoice invoice = Invoice.create(
                event.getTransaction().getCompanyId(),
                InvoiceType.BOLETA_ELECTRONICA,
                nextFolio,
                "66666666-6", // Generic public RUT for B2C sales
                "Cliente Final",
                LocalDate.now(),
                netAmount,
                vatAmount,
                totalAmount,
                java.util.Collections.emptyList()
            );

            createInvoiceUseCase.createInvoice(invoice);
            logger.info("Successfully generated Boleta con folio {} para POS transaction: {}", nextFolio, event.getTransaction().getId());
        } catch (Exception e) {
            logger.error("Error generating Boleta for POS transaction: {}", event.getTransaction().getId(), e);
        }
    }
}
