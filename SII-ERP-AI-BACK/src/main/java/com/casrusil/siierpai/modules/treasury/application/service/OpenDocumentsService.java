package com.casrusil.siierpai.modules.treasury.application.service;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.PaymentStatus;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.modules.treasury.domain.port.in.OpenDocumentsUseCase;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Documentos abiertos con el criterio de la tesorería (B28 y B34). Sale de
 * {@link TreasuryAiPredictorServiceImpl} (H6) para que la proyección de /treasury, el contexto
 * de la IA y la tarjeta "Facturas pendientes" del panel usen la misma regla, sin copiarla.
 */
@Service
public class OpenDocumentsService implements OpenDocumentsUseCase {

    /** Tipo de referencia de los asientos de pago de una factura (registro de pagos, B2). */
    static final String PAYMENT_REFERENCE_TYPE =
            com.casrusil.siierpai.modules.accounting.application.service.PartnerPaymentService.REFERENCE_TYPE;

    private final InvoiceRepository invoiceRepository;
    private final AccountingEntryRepository entryRepository;

    public OpenDocumentsService(InvoiceRepository invoiceRepository, AccountingEntryRepository entryRepository) {
        this.invoiceRepository = invoiceRepository;
        this.entryRepository = entryRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<OpenDocument> openDocuments(CompanyId companyId) {
        List<AccountingEntry> entries = entryRepository.findByCompanyId(companyId);
        Map<String, BigDecimal> paidByInvoice = paymentsByInvoice(entries);
        Set<UUID> postedInvoices = postedInvoiceIds(entries);
        List<OpenDocument> open = new ArrayList<>();
        for (Invoice invoice : invoiceRepository.findByCompanyId(companyId)) {
            if (!isOpen(invoice)) {
                continue;
            }
            BigDecimal amount = pendingAmount(invoice, paidByInvoice);
            if (amount.signum() == 0) {
                continue;
            }
            boolean posted = invoice.getId() != null && postedInvoices.contains(invoice.getId());
            open.add(new OpenDocument(invoice, invoice.getTransactionType() == TransactionType.SALE, amount, posted));
        }
        return open;
    }

    /** Facturas con asiento propio (el asiento de la factura lleva su id como documento origen). */
    static Set<UUID> postedInvoiceIds(List<AccountingEntry> entries) {
        Set<UUID> posted = new java.util.HashSet<>();
        for (AccountingEntry entry : entries) {
            if (entry.getSourceDocumentId() != null) {
                posted.add(entry.getSourceDocumentId());
            }
        }
        return posted;
    }

    /**
     * Pagos registrados por factura: suma de los asientos PAYMENT, por id de la factura.
     * Recorre todos los asientos de la empresa; si el volumen crece, cambiar por una
     * consulta filtrada por tipo de referencia (coordinacion/DEUDA-TECNICA.md, V5-01).
     */
    static Map<String, BigDecimal> paymentsByInvoice(List<AccountingEntry> entries) {
        Map<String, BigDecimal> paid = new HashMap<>();
        for (AccountingEntry entry : entries) {
            if (PAYMENT_REFERENCE_TYPE.equals(entry.getReferenceType()) && entry.getReferenceId() != null) {
                paid.merge(entry.getReferenceId(), entry.getTotalDebit(), BigDecimal::add);
            }
        }
        return paid;
    }

    /**
     * Saldo por cobrar o pagar del documento: total menos pagos registrados (nunca
     * negativo). Las notas de crédito restan con su total.
     */
    static BigDecimal pendingAmount(Invoice invoice, Map<String, BigDecimal> paidByInvoice) {
        BigDecimal signed = signedAmount(invoice);
        if (signed.signum() <= 0 || invoice.getId() == null) {
            return signed;
        }
        BigDecimal paid = paidByInvoice.getOrDefault(invoice.getId().toString(), BigDecimal.ZERO);
        BigDecimal pending = signed.subtract(paid);
        return pending.signum() > 0 ? pending : BigDecimal.ZERO;
    }

    /** Abierto: pendiente o vencido, no anulado, no guía de despacho ni boleta pagada. */
    static boolean isOpen(Invoice invoice) {
        if (invoice.getTransactionType() != TransactionType.SALE
                && invoice.getTransactionType() != TransactionType.PURCHASE) {
            return false;
        }
        PaymentStatus status = invoice.getStatus();
        if (status != PaymentStatus.PENDING && status != PaymentStatus.OVERDUE) {
            return false;
        }
        if (invoice.getType() == InvoiceType.GUIA_DESPACHO_ELECTRONICA) {
            return false;
        }
        String dteStatus = invoice.getDteStatus();
        return dteStatus == null || !dteStatus.toUpperCase(Locale.ROOT).startsWith("RECHAZ");
    }

    /** Las notas de crédito restan del cobro o pago del documento que corrigen. */
    static BigDecimal signedAmount(Invoice invoice) {
        BigDecimal total = invoice.getTotalAmount() != null ? invoice.getTotalAmount() : BigDecimal.ZERO;
        InvoiceType type = invoice.getType();
        boolean creditNote = type == InvoiceType.NOTA_CREDITO_ELECTRONICA
                || type == InvoiceType.NOTA_CREDITO_EXPORTACION_ELECTRONICA;
        return creditNote ? total.negate() : total;
    }
}
