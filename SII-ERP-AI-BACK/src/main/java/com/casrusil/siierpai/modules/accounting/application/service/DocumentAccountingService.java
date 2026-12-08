package com.casrusil.siierpai.modules.accounting.application.service;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountConstants;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryBuilder;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryService;
import com.casrusil.siierpai.modules.accounting.infrastructure.seed.ChileanChartOfAccountsSeeder;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Genera el asiento contable de un documento tributario (factura, boleta, nota).
 *
 * <h2>Cuándo se contabiliza (decisión B-13 + ronda P2)</h2>
 * <ul>
 * <li><b>Compras</b> (cualquier origen): al registrarse. No esperan aceptación
 * del SII: el documento lo emitió un tercero.</li>
 * <li><b>Ventas importadas</b> (RCV del SII o CSV del registro): al
 * registrarse. Si están en el RCV, el SII ya las recibió.</li>
 * <li><b>Ventas emitidas por la empresa</b>: solo cuando el SII las acepta
 * ({@code InvoiceSiiAcceptedEvent}), con fecha contable = fecha de
 * emisión.</li>
 * </ul>
 *
 * <h2>Idempotencia</h2>
 * Un documento genera a lo sumo un asiento: se comprueba
 * {@code source_document_id} antes de crear y la base tiene un índice único
 * (company_id, source_document_id) que lo garantiza también ante concurrencia.
 *
 * <h2>Documentos que NO se contabilizan aquí</h2>
 * Guía de despacho (52): no es venta. Liquidación factura (43) y factura de
 * compra (46, con IVA retenido): reglas no implementadas todavía; el cierre de
 * período los lista como "sin asiento" en vez de inventar un tratamiento.
 */
@Service
public class DocumentAccountingService {

    private static final Logger log = LoggerFactory.getLogger(DocumentAccountingService.class);

    /**
     * Origen que deberá marcar la emisión propia (pendiente en invoicing, ver
     * informe A3 "Necesito de otros"). Mientras no exista, una venta emitida se
     * reconoce como origen MANUAL_IMPORT con líneas de detalle (la importación
     * CSV/RCV nunca trae líneas).
     */
    public static final String ORIGIN_EMISSION = "DTE_EMISSION";

    public static final String REFERENCE_TYPE = "INVOICE";

    /** Momento en que se pide contabilizar. */
    public enum Trigger {
        /** El documento se registró (creación, importación, sincronización RCV). */
        REGISTERED,
        /** El SII aceptó el DTE emitido. */
        SII_ACCEPTED
    }

    /** Resultado, para trazabilidad en tests y en el cierre de período. */
    public enum Outcome {
        CREATED, ALREADY_ACCOUNTED, WAITING_SII_ACCEPTANCE, NOT_ACCOUNTABLE, UNSUPPORTED_TYPE, INVALID_AMOUNTS
    }

    private static final Set<Integer> CREDIT_NOTES = Set.of(61, 112);
    private static final Set<Integer> INVOICE_LIKE = Set.of(33, 34, 39, 41, 56, 58, 110, 111);
    private static final Set<Integer> EXEMPT_TYPES = Set.of(34, 41, 110, 111, 112);
    private static final Set<Integer> NOT_ACCOUNTABLE = Set.of(52);

    private final AccountingEntryService accountingEntryService;
    private final AccountingEntryRepository accountingEntryRepository;
    private final AccountRepository accountRepository;
    private final F29AlertService f29AlertService;

    public DocumentAccountingService(AccountingEntryService accountingEntryService,
            AccountingEntryRepository accountingEntryRepository,
            AccountRepository accountRepository,
            F29AlertService f29AlertService) {
        this.accountingEntryService = accountingEntryService;
        this.accountingEntryRepository = accountingEntryRepository;
        this.accountRepository = accountRepository;
        this.f29AlertService = f29AlertService;
    }

    /** ¿Es una venta emitida por la propia empresa (espera aceptación del SII)? */
    public static boolean isOwnEmission(Invoice invoice) {
        if (invoice.getTransactionType() != TransactionType.SALE) {
            return false;
        }
        if (ORIGIN_EMISSION.equals(invoice.getOrigin())) {
            return true;
        }
        return Invoice.ORIGIN_MANUAL.equals(invoice.getOrigin())
                && invoice.getItems() != null && !invoice.getItems().isEmpty();
    }

    /** ¿Este documento debería tener asiento a esta altura de su ciclo? */
    public static boolean expectsEntry(Invoice invoice) {
        int code = typeCode(invoice);
        if (!CREDIT_NOTES.contains(code) && !INVOICE_LIKE.contains(code)) {
            return false;
        }
        if (isOwnEmission(invoice)) {
            String status = invoice.getDteStatus();
            return status != null && status.startsWith("ACEPTADO");
        }
        return true;
    }

    @Transactional
    public Outcome account(Invoice invoice, Trigger trigger) {
        if (invoice == null || invoice.getCompanyId() == null || invoice.getId() == null) {
            return Outcome.NOT_ACCOUNTABLE;
        }
        int code = typeCode(invoice);
        if (NOT_ACCOUNTABLE.contains(code)) {
            return Outcome.NOT_ACCOUNTABLE;
        }
        if (!CREDIT_NOTES.contains(code) && !INVOICE_LIKE.contains(code)) {
            log.warn("Documento tipo {} folio {} sin regla contable implementada: queda sin asiento", code,
                    invoice.getFolio());
            return Outcome.UNSUPPORTED_TYPE;
        }
        if (trigger == Trigger.REGISTERED && isOwnEmission(invoice)) {
            return Outcome.WAITING_SII_ACCEPTANCE;
        }
        if (accountingEntryRepository.existsBySourceDocument(invoice.getCompanyId(), invoice.getId())) {
            return Outcome.ALREADY_ACCOUNTED;
        }

        Optional<AccountingEntry> entry = buildEntry(invoice, pendingGoodsReceived(invoice));
        if (entry.isEmpty()) {
            return Outcome.INVALID_AMOUNTS;
        }
        ensureAccounts(invoice, entry.get());
        accountingEntryService.recordEntry(entry.get());
        // Período ya cerrado/declarado: el asiento queda en su fecha y se deja
        // una alerta para rectificar el F29 (no se reabre nada automáticamente).
        f29AlertService.registerIfPeriodClosed(invoice);
        return Outcome.CREATED;
    }

    /** Construye el asiento (sin persistir). Vacío si los montos no cuadran. */
    public Optional<AccountingEntry> buildEntry(Invoice invoice) {
        return buildEntry(invoice, BigDecimal.ZERO);
    }

    /**
     * Saldo de "Facturas por recibir" (210110) con el proveedor de una compra: lo
     * recibido por órdenes de compra cuya factura todavía no se contabiliza. Cero
     * para ventas y notas de crédito.
     */
    BigDecimal pendingGoodsReceived(Invoice invoice) {
        if (invoice.getTransactionType() != TransactionType.PURCHASE || CREDIT_NOTES.contains(typeCode(invoice))) {
            return BigDecimal.ZERO;
        }
        String supplier = normalizeRut(invoice.getIssuerRut());
        if (supplier.isEmpty()) {
            return BigDecimal.ZERO;
        }
        // Una consulta que suma el saldo de 210110 por empresa y RUT (no recorre los asientos).
        BigDecimal balance = accountingEntryRepository.creditBalanceWithTaxPayer(invoice.getCompanyId(),
                AccountConstants.FACTURAS_POR_RECIBIR, supplier);
        return nz(balance).max(BigDecimal.ZERO);
    }

    private static String normalizeRut(String rut) {
        return rut == null ? "" : rut.replace(".", "").replace(" ", "").trim().toUpperCase();
    }

    /**
     * Construye el asiento. En una compra, hasta {@code pendingGoodsReceived} del neto
     * se carga a "Facturas por recibir" (la mercadería ya entró al recibir la orden de
     * compra, con su deuda): así la factura no duplica ni el stock ni la deuda.
     */
    public Optional<AccountingEntry> buildEntry(Invoice invoice, BigDecimal pendingGoodsReceived) {
        BigDecimal total = nz(invoice.getTotalAmount());
        BigDecimal tax = nz(invoice.getTaxAmount());
        BigDecimal net = nz(invoice.getNetAmount());
        int code = typeCode(invoice);
        boolean exemptDoc = EXEMPT_TYPES.contains(code);
        if (exemptDoc) {
            tax = BigDecimal.ZERO;
        }
        if (total.signum() <= 0 || tax.signum() < 0 || net.signum() < 0) {
            log.warn("Documento {} folio {}: montos inválidos (total {}, neto {}, IVA {})", code,
                    invoice.getFolio(), total, net, tax);
            return Optional.empty();
        }
        if (exemptDoc) {
            net = BigDecimal.ZERO; // todo el documento es exento
        }
        // Lo que no es neto afecto ni IVA es exento (o no gravado).
        BigDecimal exempt = total.subtract(net).subtract(tax);
        if (exempt.signum() < 0) {
            log.warn("Documento {} folio {}: neto + IVA ({}) supera el total ({})", code, invoice.getFolio(),
                    net.add(tax), total);
            return Optional.empty();
        }

        boolean creditNote = CREDIT_NOTES.contains(code);
        boolean purchase = invoice.getTransactionType() == TransactionType.PURCHASE;
        AccountingEntryBuilder builder = new AccountingEntryBuilder();

        if (purchase) {
            BigDecimal commonUse = nz(invoice.getCommonUseVatAmount()).min(tax).max(BigDecimal.ZERO);
            String netAccount = classifyPurchase(invoice);
            side(builder, creditNote, false, AccountConstants.PROVEEDORES_NACIONALES, "Proveedores Nacionales", total);
            side(builder, creditNote, true, AccountConstants.IVA_CREDITO, "IVA Crédito Fiscal", tax.subtract(commonUse));
            side(builder, creditNote, true, AccountConstants.IVA_CREDITO_USO_COMUN, "IVA Crédito Fiscal Uso Común",
                    commonUse);
            BigDecimal netTotal = net.add(exempt);
            BigDecimal fromReceipts = creditNote ? BigDecimal.ZERO
                    : nz(pendingGoodsReceived).max(BigDecimal.ZERO).min(netTotal);
            side(builder, creditNote, true, AccountConstants.FACTURAS_POR_RECIBIR, "Facturas por Recibir",
                    fromReceipts);
            side(builder, creditNote, true, netAccount, accountName(netAccount), netTotal.subtract(fromReceipts));
        } else {
            side(builder, creditNote, true, AccountConstants.CLIENTES_NACIONALES, "Clientes Nacionales", total);
            side(builder, creditNote, false, AccountConstants.IVA_DEBITO, "IVA Débito Fiscal", tax);
            side(builder, creditNote, false, AccountConstants.VENTAS_NACIONALES, "Ventas Nacionales", net);
            side(builder, creditNote, false, AccountConstants.VENTAS_EXENTAS, "Ventas Exentas", exempt);
        }

        if (!builder.isBalanced()) {
            return Optional.empty();
        }
        List<AccountingEntryLine> lines = builder.build();
        String counterpartRut = purchase ? invoice.getIssuerRut() : invoice.getReceiverRut();
        String counterpartName = !purchase && hasText(invoice.getReceiverName())
                ? invoice.getReceiverName()
                : invoice.getBusinessName();
        String kind = purchase ? "Compra" : "Venta";
        String description = String.format("%s %s N° %s%s", kind,
                invoice.getType() != null ? invoice.getType().getDescription() : String.valueOf(code),
                invoice.getFolio(),
                hasText(counterpartName) ? " — " + counterpartName : "");

        return Optional.of(new AccountingEntry(
                null,
                invoice.getCompanyId(),
                invoice.getDate(), // fecha contable = fecha de emisión del documento
                truncate(description, 255),
                String.valueOf(invoice.getFolio()),
                REFERENCE_TYPE,
                counterpartRut,
                counterpartName,
                String.valueOf(code),
                String.valueOf(invoice.getFolio()),
                "POSTED",
                lines,
                purchase ? EntryType.PURCHASE : EntryType.SALE,
                invoice.getId()));
    }

    /**
     * Línea al lado "natural" (debe si naturalDebit) o al contrario si es nota de
     * crédito, que revierte el documento original.
     */
    private static void side(AccountingEntryBuilder builder, boolean creditNote, boolean naturalDebit,
            String account, String name, BigDecimal amount) {
        if (amount == null || amount.signum() == 0) {
            return;
        }
        boolean debit = naturalDebit != creditNote;
        builder.addLine(account, name, debit ? amount : BigDecimal.ZERO, debit ? BigDecimal.ZERO : amount);
    }

    /**
     * Cuenta del neto de una compra. Heurística por glosa heredada del listener
     * anterior; por defecto "Existencias por Clasificar" (activo transitorio) para
     * que el contador reclasifique.
     */
    static String classifyPurchase(Invoice invoice) {
        String glosa = ((invoice.getBusinessName() == null ? "" : invoice.getBusinessName()) + " "
                + (invoice.getItemsSummary() == null ? "" : invoice.getItemsSummary())).toUpperCase();
        if (nz(invoice.getFixedAssetAmount()).signum() > 0
                || containsAny(glosa, "MAQUINARIA", "EQUIPO", "COMPUTADOR", "VEHICULO", "MUEBLE")) {
            return AccountConstants.ACTIVO_FIJO;
        }
        if (containsAny(glosa, "ARRIENDO", "LUZ", "AGUA", "INTERNET", "ASESORIA", "SERVICIO", "COMISION",
                "SEGURO")) {
            return AccountConstants.GASTOS_GENERALES;
        }
        if (containsAny(glosa, "ALIMENTOS", "BEBIDAS", "DISTRIBUIDORA", "CARNES", "SUPERMERCADO", "HARINA",
                "ABARROTES")) {
            return AccountConstants.EXISTENCIAS;
        }
        return AccountConstants.EXISTENCIAS_POR_CLASIFICAR;
    }

    private static String accountName(String code) {
        return switch (code) {
            case AccountConstants.EXISTENCIAS -> "Mercaderías";
            case AccountConstants.GASTOS_GENERALES -> "Gastos Generales";
            case AccountConstants.ACTIVO_FIJO -> "Activo Fijo (PPE)";
            case AccountConstants.EXISTENCIAS_POR_CLASIFICAR -> "Existencias por Clasificar";
            default -> "Cuenta " + code;
        };
    }

    /** Si a la empresa le falta alguna cuenta del asiento, siembra el plan estándar (idempotente). */
    private void ensureAccounts(Invoice invoice, AccountingEntry entry) {
        boolean missing = entry.getLines().stream()
                .anyMatch(line -> accountRepository.findByCode(invoice.getCompanyId(), line.accountCode()).isEmpty());
        if (missing) {
            ChileanChartOfAccountsSeeder.seedAccountsForCompany(invoice.getCompanyId(), accountRepository);
        }
    }

    private static int typeCode(Invoice invoice) {
        return invoice.getType() != null ? invoice.getType().getCode() : -1;
    }

    private static boolean containsAny(String text, String... words) {
        for (String w : words) {
            if (text.contains(w)) {
                return true;
            }
        }
        return false;
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
