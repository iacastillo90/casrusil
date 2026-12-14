package com.casrusil.siierpai.modules.treasury.domain.port.in;

import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;

import java.math.BigDecimal;
import java.util.List;

/**
 * Documentos abiertos por cobrar y por pagar, con el criterio único de la tesorería (B34):
 * abierto (pendiente o vencido, no anulado ni rechazado, no guía de despacho), por su saldo
 * pendiente (total menos pagos registrados; las notas de crédito restan) y marcado como
 * contabilizado solo si tiene asiento propio. Lo usan la proyección de /treasury, el
 * contexto de la IA y la tarjeta "Facturas pendientes" del panel, para que los tres
 * cuenten lo mismo.
 */
public interface OpenDocumentsUseCase {

    /** Documentos abiertos con saldo distinto de cero, contabilizados o no. */
    List<OpenDocument> openDocuments(CompanyId companyId);

    /** Resumen de las ventas abiertas: solo las contabilizadas cuentan como por cobrar. */
    default ReceivablesSummary receivables(CompanyId companyId) {
        int count = 0;
        BigDecimal total = BigDecimal.ZERO;
        int unpostedCount = 0;
        BigDecimal unpostedTotal = BigDecimal.ZERO;
        for (OpenDocument doc : openDocuments(companyId)) {
            if (!doc.sale()) {
                continue;
            }
            if (doc.posted()) {
                total = total.add(doc.pendingAmount());
                if (doc.pendingAmount().signum() > 0) {
                    count++;
                }
            } else {
                unpostedTotal = unpostedTotal.add(doc.pendingAmount());
                if (doc.pendingAmount().signum() > 0) {
                    unpostedCount++;
                }
            }
        }
        return new ReceivablesSummary(count, total, unpostedCount, unpostedTotal);
    }

    /**
     * @param invoice       el documento
     * @param sale          venta (por cobrar) o compra (por pagar)
     * @param pendingAmount saldo pendiente; negativo en una nota de crédito
     * @param posted        tiene asiento propio (B34)
     */
    record OpenDocument(Invoice invoice, boolean sale, BigDecimal pendingAmount, boolean posted) {
    }

    /**
     * @param count         ventas contabilizadas con saldo por cobrar (sin contar notas de crédito)
     * @param total         saldo por cobrar contabilizado (las notas de crédito restan)
     * @param unpostedCount ventas abiertas sin asiento (no se suman a {@code total})
     * @param unpostedTotal saldo de esas ventas sin asiento
     */
    record ReceivablesSummary(int count, BigDecimal total, int unpostedCount, BigDecimal unpostedTotal) {
    }
}
