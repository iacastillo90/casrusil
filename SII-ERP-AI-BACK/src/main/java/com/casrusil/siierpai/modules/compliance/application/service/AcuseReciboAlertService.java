package com.casrusil.siierpai.modules.compliance.application.service;

import com.casrusil.siierpai.modules.accounting.domain.model.AnomalyWarning;
import com.casrusil.siierpai.modules.compliance.application.port.out.ClaimablePurchaseQuery;
import com.casrusil.siierpai.modules.compliance.application.port.out.ClaimablePurchaseQuery.ClaimablePurchase;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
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
 *
 * <p>V5-02: antes se leían todas las facturas de la empresa (con sus líneas) y se
 * filtraban en memoria. Ahora la base devuelve solo las compras reclamables no pagadas
 * con emisión dentro de la ventana que puede generar una alerta hoy.</p>
 */
@Service
public class AcuseReciboAlertService {

    /** Días corridos para reclamar una factura recibida (art. 4 Ley 19.983). */
    public static final int CLAIM_DAYS = 8;
    /** Se avisa cuando quedan a lo más estos días para que venza el plazo. */
    public static final int WARN_WHEN_DAYS_LEFT = 3;

    /** Documentos que admiten reclamo: facturas afectas, exentas, liquidaciones y facturas de compra. */
    public static final Set<InvoiceType> CLAIMABLE = Set.of(
            InvoiceType.FACTURA_ELECTRONICA,
            InvoiceType.FACTURA_NO_AFECTA_O_EXENTA_ELECTRONICA,
            InvoiceType.LIQUIDACION_FACTURA_ELECTRONICA,
            InvoiceType.FACTURA_COMPRA_ELECTRONICA);

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");

    private final ClaimablePurchaseQuery claimablePurchases;
    private final Clock clock;

    @Autowired
    public AcuseReciboAlertService(ClaimablePurchaseQuery claimablePurchases) {
        this(claimablePurchases, Clock.systemDefaultZone());
    }

    AcuseReciboAlertService(ClaimablePurchaseQuery claimablePurchases, Clock clock) {
        this.claimablePurchases = claimablePurchases;
        this.clock = clock;
    }

    /**
     * Alertas de la empresa a hoy, la más urgente primero. Vacía si no hay facturas en plazo.
     *
     * <p>Una factura da alerta si le quedan entre 0 y {@value #WARN_WHEN_DAYS_LEFT} días de
     * plazo, es decir si se emitió entre hoy − {@value #CLAIM_DAYS} y
     * hoy − ({@value #CLAIM_DAYS} − {@value #WARN_WHEN_DAYS_LEFT}) días: solo esa ventana se
     * lee de la base.</p>
     */
    public List<AnomalyWarning> getPendingAlerts(CompanyId companyId) {
        LocalDate today = LocalDate.now(clock);
        LocalDate from = today.minusDays(CLAIM_DAYS);
        LocalDate to = today.minusDays(CLAIM_DAYS - WARN_WHEN_DAYS_LEFT);
        return claimablePurchases.findUnpaidClaimablePurchases(companyId, from, to).stream()
                .map(p -> toWarning(p, today))
                .toList();
    }

    private static long daysLeft(LocalDate issued, LocalDate today) {
        return ChronoUnit.DAYS.between(today, issued.plusDays(CLAIM_DAYS));
    }

    private static AnomalyWarning toWarning(ClaimablePurchase invoice, LocalDate today) {
        long left = daysLeft(invoice.date(), today);
        LocalDate deadline = invoice.date().plusDays(CLAIM_DAYS);
        String supplier = invoice.businessName() != null && !invoice.businessName().isBlank()
                ? invoice.businessName() + " (" + invoice.issuerRut() + ")"
                : invoice.issuerRut();
        String when = left == 0 ? "hoy" : left == 1 ? "mañana" : "en " + left + " días";
        String message = InvoiceType.fromCode(invoice.typeCode()).getDescription() + " folio " + invoice.folio()
                + " de " + supplier
                + ", emitida el " + DATE.format(invoice.date()) + ": el plazo para reclamarla vence " + when
                + " (" + DATE.format(deadline) + "). Después queda aceptada (Ley 19.983).";
        AnomalyWarning.Severity severity = left <= 1 ? AnomalyWarning.Severity.CRITICAL
                : AnomalyWarning.Severity.WARNING;
        return new AnomalyWarning("ACUSE_RECIBO_VENCE", message, severity);
    }
}
