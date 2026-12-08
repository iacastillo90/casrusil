package com.casrusil.siierpai.modules.ai_assistant.support;

import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Documentos del dataset de la auditoría v4 (coordinacion/AUDITORIA-FRONT-4.md, "Datos de prueba"):
 * empresa A con 5 ventas y 3 compras de diciembre 2026, empresa B con una venta "SECRETO DE B".
 */
public final class AuditV4Dataset {

    public static final String SECRET_B = "SECRETO DE B Cliente";

    private AuditV4Dataset() {
    }

    public static List<Invoice> invoicesA(CompanyId a) {
        return List.of(
                sale(a, 101, 1, "78333333-3", "Cliente Uno Ltda", 1_000_000, 190_000, 1_190_000),
                sale(a, 102, 2, "78333333-3", "Cliente Uno Ltda", 2_500_000, 475_000, 2_975_000),
                sale(a, 103, 3, "78555555-4", "Cliente Dos SpA", 350_000, 66_500, 416_500),
                sale(a, 104, 4, "78555555-4", "Cliente Dos SpA", 4_200_000, 798_000, 4_998_000),
                sale(a, 105, 5, "78333333-3", "Cliente Uno Ltda", 780_000, 148_200, 928_200),
                purchase(a, 5001, 1, 1_200_000, 228_000, 1_428_000),
                purchase(a, 5002, 3, 600_000, 114_000, 714_000),
                purchase(a, 5003, 5, 2_000_000, 380_000, 2_380_000));
    }

    public static List<Invoice> invoicesB(CompanyId b) {
        return List.of(sale(b, 101, 4, "78999999-0", SECRET_B, 9_999_000, 1_899_810, 11_898_810));
    }

    private static Invoice sale(CompanyId c, long folio, int day, String rut, String name, long net, long vat,
            long total) {
        return Invoice.create(c, InvoiceType.FACTURA_ELECTRONICA, folio, "76111111-6", rut, name,
                LocalDate.of(2026, 12, day), BigDecimal.valueOf(net), BigDecimal.valueOf(vat),
                BigDecimal.valueOf(total), BigDecimal.ZERO, BigDecimal.ZERO, Invoice.ORIGIN_MANUAL,
                TransactionType.SALE, List.of());
    }

    private static Invoice purchase(CompanyId c, long folio, int day, long net, long vat, long total) {
        return Invoice.create(c, InvoiceType.FACTURA_ELECTRONICA, folio, "79444444-7", "76111111-6",
                "Proveedor Sur SA", LocalDate.of(2026, 12, day), BigDecimal.valueOf(net), BigDecimal.valueOf(vat),
                BigDecimal.valueOf(total), BigDecimal.ZERO, BigDecimal.ZERO, Invoice.ORIGIN_MANUAL,
                TransactionType.PURCHASE, List.of());
    }
}
