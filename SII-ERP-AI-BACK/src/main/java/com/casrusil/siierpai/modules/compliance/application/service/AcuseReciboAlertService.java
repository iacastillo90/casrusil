package com.casrusil.siierpai.modules.compliance.application.service;

import com.casrusil.siierpai.modules.accounting.domain.model.AnomalyWarning;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.PaymentStatus;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Alertas de acuse de recibo (Ley 19.983): facturas recibidas de la empresa cuyo
 * plazo para reclamar el contenido está por vencer.
 *
 * <p>El receptor tiene 8 días corridos desde la recepción para reclamar; pasado
 * ese plazo la factura queda aceptada irrevocablemente. Como el ERP no guarda
 * la fecha de recepción en el SII ni el acuse, se toma la fecha de emisión
 * (la más temprana posible: el plazo real nunca vence antes).</p>
 *
 * <p>B27: antes la alerta era un texto fijo ("Factura Folio #7743 de Proveedor
 * 'Computación Spa'…") guardado en una lista compartida por todas las empresas.
 * Ahora cada alerta sale de una factura de compra real de la empresa consultada;
 * si no hay ninguna en plazo, la lista viene vacía.</p>
 */
@Service
public class AcuseReciboAlertService {

    /** Días corridos para reclamar una factura recibida (art. 4 Ley 19.983). */
    public static final int CLAIM_DAYS = 8;
    /** Se avisa cuando quedan a lo más estos días para que venza el plazo. */
    public static final int WARN_WHEN_DAYS_LEFT = 3;

    /** Documentos que admiten reclamo: facturas afectas, exentas, liquidaciones y facturas de compra. */
    private static final Set<InvoiceType> CLAIMABLE = Set.of(
            InvoiceType.FACTURA_ELECTRONICA,
            InvoiceType.FACTURA_NO_AFECTA_O_EXENTA_ELECTRONICA,
            InvoiceType.LIQUIDACION_FACTURA_ELECTRONICA,
            InvoiceType.FACTURA_COMPRA_ELECTRONICA);

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");

    private final InvoiceRepository invoiceRepository;
    private final Clock clock;

    @Autowired
    public AcuseReciboAlertService(InvoiceRepository invoiceRepository) {
        this(invoiceRepository, Clock.systemDefaultZone());
    }

    AcuseReciboAlertService(InvoiceRepository invoiceRepository, Clock clock) {
        this.invoiceRepository = invoiceRepository;
        this.clock = clock;
    }

    /**
     * Alertas de la empresa a hoy, la más urgente primero. Vacía si no hay facturas en plazo.
     * Recorre todas las facturas de la empresa; si el volumen crece, cambiar por una consulta
     * de compras emitidas en los últimos {@value #CLAIM_DAYS} días (DEUDA-TECNICA.md, V5-02).
     */
    public List<AnomalyWarning> getPendingAlerts(CompanyId companyId) {
        LocalDate today = LocalDate.now(clock);
        return invoiceRepository.findByCompanyId(companyId).stream()
                .filter(AcuseReciboAlertService::isClaimable)
                .filter(i -> {
                    long left = daysLeft(i, today);
                    return left >= 0 && left <= WARN_WHEN_DAYS_LEFT;
                })
                .sorted(Comparator.comparing(Invoice::getDate))
                .map(i -> toWarning(i, today))
                .toList();
    }

    private static boolean isClaimable(Invoice invoice) {
        return invoice.getTransactionType() == TransactionType.PURCHASE
                && invoice.getDate() != null
                && CLAIMABLE.contains(invoice.getType())
                // Pagada: el receptor ya la aceptó en los hechos.
                && invoice.getStatus() != PaymentStatus.PAID;
    }

    private static long daysLeft(Invoice invoice, LocalDate today) {
        return ChronoUnit.DAYS.between(today, invoice.getDate().plusDays(CLAIM_DAYS));
    }

    private static AnomalyWarning toWarning(Invoice invoice, LocalDate today) {
        long left = daysLeft(invoice, today);
        LocalDate deadline = invoice.getDate().plusDays(CLAIM_DAYS);
        String supplier = invoice.getBusinessName() != null && !invoice.getBusinessName().isBlank()
                ? invoice.getBusinessName() + " (" + invoice.getIssuerRut() + ")"
                : invoice.getIssuerRut();
        String when = left == 0 ? "hoy" : left == 1 ? "mañana" : "en " + left + " días";
        String message = invoice.getType().getDescription() + " folio " + invoice.getFolio() + " de " + supplier
                + ", emitida el " + DATE.format(invoice.getDate()) + ": el plazo para reclamarla vence " + when
                + " (" + DATE.format(deadline) + "). Después queda aceptada (Ley 19.983).";
        AnomalyWarning.Severity severity = left <= 1 ? AnomalyWarning.Severity.CRITICAL
                : AnomalyWarning.Severity.WARNING;
        return new AnomalyWarning("ACUSE_RECIBO_VENCE", message, severity);
    }
}
