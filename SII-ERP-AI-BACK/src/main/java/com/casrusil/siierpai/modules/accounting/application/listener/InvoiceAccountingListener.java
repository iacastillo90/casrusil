package com.casrusil.siierpai.modules.accounting.application.listener;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountConstants;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryBuilder;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryService;
import com.casrusil.siierpai.modules.invoicing.domain.event.InvoiceCreatedEvent;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * Genera el asiento contable de cada documento tributario que entra al sistema.
 *
 * <p>Reglas:
 * <ul>
 * <li><b>Idempotencia:</b> la referencia del asiento es el id interno del documento, así que un
 * mismo documento nunca se contabiliza dos veces (antes se usaba el folio, que se repite entre
 * proveedores y tipos de documento).</li>
 * <li><b>Notas de crédito (61, 112):</b> generan el asiento inverso al de la factura.</li>
 * <li><b>Montos exentos:</b> lo que el total tiene por sobre neto + IVA va a Ventas Exentas en las
 * ventas y se suma al costo o gasto en las compras. Antes ese monto dejaba el asiento descuadrado
 * y la factura quedaba sin contabilizar.</li>
 * <li><b>Activo fijo:</b> el monto informado como activo fijo se separa del resto del neto.</li>
 * <li><b>Sin silencios:</b> un asiento que no cuadra es un error y se lanza, en vez de omitirse.
 * Como el listener corre dentro de la transacción de creación, el documento no queda guardado sin
 * su asiento.</li>
 * </ul>
 * Las guías de despacho (52) no generan asiento: no son documentos de venta ni de compra.
 */
@Component
public class InvoiceAccountingListener {

    public static final String REFERENCE_TYPE = "INVOICE";

    private static final Logger log = LoggerFactory.getLogger(InvoiceAccountingListener.class);

    private final AccountingEntryService accountingEntryService;
    private final InvoiceRepository invoiceRepository;
    private final AccountingEntryRepository accountingEntryRepository;

    public InvoiceAccountingListener(AccountingEntryService accountingEntryService,
            InvoiceRepository invoiceRepository,
            AccountingEntryRepository accountingEntryRepository) {
        this.accountingEntryService = accountingEntryService;
        this.invoiceRepository = invoiceRepository;
        this.accountingEntryRepository = accountingEntryRepository;
    }

    @EventListener
    public void handle(InvoiceCreatedEvent event) {
        Invoice invoice = invoiceRepository.findById(event.invoice().getId()).orElse(event.invoice());

        if (invoice.getType() == InvoiceType.GUIA_DESPACHO_ELECTRONICA) {
            return;
        }

        String referenceId = invoice.getId().toString();
        if (accountingEntryRepository.existsByReference(invoice.getCompanyId(), REFERENCE_TYPE, referenceId)) {
            log.info("El documento {} folio {} ya tiene asiento; no se vuelve a contabilizar",
                    invoice.getType().getCode(), invoice.getFolio());
            return;
        }

        AccountingEntry entry = isPurchase(invoice) ? buildPurchaseEntry(invoice) : buildSaleEntry(invoice);
        accountingEntryService.recordEntry(entry);
    }

    private boolean isPurchase(Invoice invoice) {
        return invoice.getTransactionType() == TransactionType.PURCHASE;
    }

    AccountingEntry buildPurchaseEntry(Invoice invoice) {
        boolean reverse = invoice.getType().isCreditNote();
        AccountingEntryBuilder builder = new AccountingEntryBuilder();

        BigDecimal net = amount(invoice.getNetAmount());
        BigDecimal tax = amount(invoice.getTaxAmount());
        BigDecimal exempt = invoice.getExemptAmount();
        BigDecimal fixedAsset = amount(invoice.getFixedAssetAmount()).min(net);

        // Debe: activo fijo informado en el documento.
        if (fixedAsset.signum() > 0) {
            add(builder, reverse, AccountConstants.ACTIVO_FIJO, "Activo Fijo", fixedAsset, true);
        }

        // Debe: resto del neto más lo exento, a la cuenta que corresponda según la glosa.
        BigDecimal classified = net.subtract(fixedAsset).add(exempt);
        if (classified.signum() > 0) {
            String accountCode = determineAssetOrExpenseAccount(invoice);
            add(builder, reverse, accountCode, getAccountName(accountCode), classified, true);
        }

        // Debe: IVA crédito fiscal.
        if (tax.signum() > 0) {
            add(builder, reverse, AccountConstants.IVA_CREDITO, "IVA Crédito Fiscal", tax, true);
        }

        // Haber: proveedores por el total.
        add(builder, reverse, AccountConstants.PROVEEDORES_NACIONALES, "Proveedores Nacionales",
                amount(invoice.getTotalAmount()), false);

        return toEntry(invoice, builder, (reverse ? "Nota de crédito de compra: " : "Compra: "),
                invoice.getIssuerRut(), EntryType.PURCHASE);
    }

    AccountingEntry buildSaleEntry(Invoice invoice) {
        boolean reverse = invoice.getType().isCreditNote();
        AccountingEntryBuilder builder = new AccountingEntryBuilder();

        BigDecimal net = amount(invoice.getNetAmount());
        BigDecimal tax = amount(invoice.getTaxAmount());
        BigDecimal exempt = invoice.getExemptAmount();

        // Debe: clientes por el total.
        add(builder, reverse, AccountConstants.CLIENTES_NACIONALES, "Clientes Nacionales",
                amount(invoice.getTotalAmount()), true);

        // Haber: IVA débito fiscal.
        if (tax.signum() > 0) {
            add(builder, reverse, AccountConstants.IVA_DEBITO, "IVA Débito Fiscal", tax, false);
        }

        // Haber: ventas afectas por el neto.
        if (net.signum() > 0) {
            add(builder, reverse, AccountConstants.VENTAS_NACIONALES, "Ventas Nacionales", net, false);
        }

        // Haber: ventas exentas (facturas o boletas exentas, o la parte exenta de una factura afecta).
        if (exempt.signum() > 0) {
            add(builder, reverse, AccountConstants.VENTAS_EXENTAS, "Ventas Exentas", exempt, false);
        }

        return toEntry(invoice, builder, (reverse ? "Nota de crédito de venta: " : "Venta: "),
                invoice.getReceiverRut(), EntryType.SALE);
    }

    private AccountingEntry toEntry(Invoice invoice, AccountingEntryBuilder builder, String descriptionPrefix,
            String counterpartRut, EntryType type) {
        if (!builder.isBalanced()) {
            throw new IllegalStateException("El asiento del documento " + invoice.getType().getCode() + " folio "
                    + invoice.getFolio() + " no cuadra: revise neto, IVA y total del documento.");
        }
        String businessName = invoice.getBusinessName() != null ? invoice.getBusinessName() : "";
        return new AccountingEntry(
                invoice.getCompanyId(),
                invoice.getDate(), // Fecha contable = fecha de emisión
                descriptionPrefix + businessName + " (folio " + invoice.getFolio() + ")",
                invoice.getId().toString(),
                REFERENCE_TYPE,
                counterpartRut,
                businessName,
                String.valueOf(invoice.getType().getCode()),
                String.valueOf(invoice.getFolio()),
                "POSTED",
                builder.build(),
                type);
    }

    /** Agrega una línea al debe o al haber; en una nota de crédito el lado se invierte. */
    private static void add(AccountingEntryBuilder builder, boolean reverse, String code, String name,
            BigDecimal value, boolean debitSide) {
        boolean debit = debitSide != reverse;
        builder.addLine(code, name, debit ? value : BigDecimal.ZERO, debit ? BigDecimal.ZERO : value);
    }

    private static BigDecimal amount(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }

    private String determineAssetOrExpenseAccount(Invoice invoice) {
        String glosa = ((invoice.getBusinessName() != null ? invoice.getBusinessName() : "") + " "
                + invoice.getItemsSummary()).toUpperCase();

        // 1. Reglas de Activo Fijo
        if (glosa.contains("MAQUINARIA") || glosa.contains("EQUIPO") || glosa.contains("COMPUTADOR")
                || glosa.contains("VEHICULO") || glosa.contains("MUEBLE")) {
            return AccountConstants.ACTIVO_FIJO;
        }

        // 2. Reglas de Gastos Puros (Servicios)
        if (glosa.contains("ARRIENDO") || glosa.contains("LUZ") || glosa.contains("AGUA")
                || glosa.contains("INTERNET") || glosa.contains("ASESORIA") || glosa.contains("SERVICIO")
                || glosa.contains("COMISION") || glosa.contains("SEGURO")) {
            return AccountConstants.GASTOS_GENERALES;
        }

        // 3. Reglas de Inventario (Compras del Giro)
        if (glosa.contains("ALIMENTOS") || glosa.contains("BEBIDAS") || glosa.contains("DISTRIBUIDORA")
                || glosa.contains("CARNES") || glosa.contains("SUPERMERCADO") || glosa.contains("HARINA")
                || glosa.contains("ABARROTES")) {
            return AccountConstants.EXISTENCIAS;
        }

        // 4. Default: Existencias por Clasificar (Activo Transitorio)
        return AccountConstants.EXISTENCIAS_POR_CLASIFICAR;
    }

    private String getAccountName(String code) {
        return switch (code) {
            case AccountConstants.EXISTENCIAS -> "Mercaderías (Existencias)";
            case AccountConstants.GASTOS_GENERALES -> "Gastos Generales";
            case AccountConstants.ACTIVO_FIJO -> "Activo Fijo";
            case AccountConstants.EXISTENCIAS_POR_CLASIFICAR -> "Existencias por Clasificar";
            default -> "Cuenta " + code;
        };
    }
}
