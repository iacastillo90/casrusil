package com.casrusil.siierpai.modules.accounting.application.listener;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountConstants;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryService;
import com.casrusil.siierpai.modules.invoicing.domain.event.InvoiceCreatedEvent;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InvoiceAccountingListenerTest {

    private static final LocalDate DATE = LocalDate.of(2025, 3, 10);

    @InjectMocks
    private InvoiceAccountingListener listener;

    @Mock
    private AccountingEntryService accountingEntryService;

    @Mock
    private InvoiceRepository invoiceRepository;

    @Mock
    private AccountingEntryRepository accountingEntryRepository;

    private final CompanyId companyId = CompanyId.random();

    private Invoice doc(InvoiceType type, TransactionType tx, String businessName, String net, String tax,
            String total, String fixedAsset) {
        return Invoice.create(companyId, type, 123L, "76123456-0", "76987654-3", businessName, DATE,
                new BigDecimal(net), new BigDecimal(tax), new BigDecimal(total), new BigDecimal(fixedAsset),
                BigDecimal.ZERO, "SII", tx, Collections.emptyList());
    }

    private AccountingEntry record(Invoice invoice) {
        when(invoiceRepository.findById(invoice.getId())).thenReturn(Optional.of(invoice));
        listener.handle(new InvoiceCreatedEvent(invoice));
        ArgumentCaptor<AccountingEntry> captor = ArgumentCaptor.forClass(AccountingEntry.class);
        verify(accountingEntryService).recordEntry(captor.capture());
        AccountingEntry entry = captor.getValue();
        BigDecimal debit = entry.getLines().stream().map(AccountingEntryLine::debit).reduce(BigDecimal.ZERO,
                BigDecimal::add);
        BigDecimal credit = entry.getLines().stream().map(AccountingEntryLine::credit).reduce(BigDecimal.ZERO,
                BigDecimal::add);
        assertEquals(0, debit.compareTo(credit), "el asiento debe cuadrar");
        return entry;
    }

    private static AccountingEntryLine line(AccountingEntry entry, String code) {
        return entry.getLines().stream().filter(l -> l.accountCode().equals(code)).findFirst()
                .orElseThrow(() -> new AssertionError("falta la cuenta " + code + " en " + entry.getLines()));
    }

    private static void assertAmount(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), "esperado " + expected + " y fue " + actual);
    }

    @Test
    void facturaDeVenta_generaClientesContraVentasEIvaDebito() {
        Invoice invoice = doc(InvoiceType.FACTURA_ELECTRONICA, TransactionType.SALE, "Cliente SpA", "1000", "190",
                "1190", "0");

        AccountingEntry entry = record(invoice);

        assertEquals(InvoiceAccountingListener.REFERENCE_TYPE, entry.getReferenceType());
        assertEquals(invoice.getId().toString(), entry.getReferenceId(), "la referencia es el id del documento");
        assertEquals(DATE, entry.getEntryDate());
        assertEquals(3, entry.getLines().size());
        assertAmount("1190", line(entry, AccountConstants.CLIENTES_NACIONALES).debit());
        assertAmount("190", line(entry, AccountConstants.IVA_DEBITO).credit());
        assertAmount("1000", line(entry, AccountConstants.VENTAS_NACIONALES).credit());
    }

    @Test
    void documentoYaContabilizado_noSeContabilizaDosVeces() {
        Invoice invoice = doc(InvoiceType.FACTURA_ELECTRONICA, TransactionType.SALE, "Cliente SpA", "1000", "190",
                "1190", "0");
        when(invoiceRepository.findById(invoice.getId())).thenReturn(Optional.of(invoice));
        when(accountingEntryRepository.existsByReference(companyId, "INVOICE", invoice.getId().toString()))
                .thenReturn(true);

        listener.handle(new InvoiceCreatedEvent(invoice));

        verify(accountingEntryService, never()).recordEntry(any());
    }

    @Test
    void notaDeCreditoDeVenta_reversaElAsiento() {
        Invoice invoice = doc(InvoiceType.NOTA_CREDITO_ELECTRONICA, TransactionType.SALE, "Cliente SpA", "500",
                "95", "595", "0");

        AccountingEntry entry = record(invoice);

        assertAmount("595", line(entry, AccountConstants.CLIENTES_NACIONALES).credit());
        assertAmount("95", line(entry, AccountConstants.IVA_DEBITO).debit());
        assertAmount("500", line(entry, AccountConstants.VENTAS_NACIONALES).debit());
    }

    @Test
    void facturaExentaDeVenta_vaAVentasExentasSinIva() {
        Invoice invoice = doc(InvoiceType.FACTURA_NO_AFECTA_O_EXENTA_ELECTRONICA, TransactionType.SALE,
                "Cliente SpA", "0", "0", "800", "0");

        AccountingEntry entry = record(invoice);

        assertEquals(2, entry.getLines().size());
        assertAmount("800", line(entry, AccountConstants.CLIENTES_NACIONALES).debit());
        assertAmount("800", line(entry, AccountConstants.VENTAS_EXENTAS).credit());
    }

    @Test
    void facturaConParteExenta_cuadraYSeparaLoExento() {
        // Antes este documento quedaba descuadrado (1.390 contra 1.190) y no se contabilizaba.
        Invoice invoice = doc(InvoiceType.FACTURA_ELECTRONICA, TransactionType.SALE, "Cliente SpA", "1000", "190",
                "1390", "0");

        AccountingEntry entry = record(invoice);

        assertAmount("1390", line(entry, AccountConstants.CLIENTES_NACIONALES).debit());
        assertAmount("1000", line(entry, AccountConstants.VENTAS_NACIONALES).credit());
        assertAmount("200", line(entry, AccountConstants.VENTAS_EXENTAS).credit());
    }

    @Test
    void compraConActivoFijo_separaElActivoDelGasto() {
        Invoice invoice = doc(InvoiceType.FACTURA_ELECTRONICA, TransactionType.PURCHASE, "Arriendo Oficinas Ltda",
                "10000", "1900", "11900", "4000");

        AccountingEntry entry = record(invoice);

        assertEquals(com.casrusil.siierpai.modules.accounting.domain.model.EntryType.PURCHASE, entry.getType());
        assertEquals("76123456-0", entry.getTaxPayerId(), "en una compra la contraparte es el emisor");
        assertAmount("4000", line(entry, AccountConstants.ACTIVO_FIJO).debit());
        assertAmount("6000", line(entry, AccountConstants.GASTOS_GENERALES).debit());
        assertAmount("1900", line(entry, AccountConstants.IVA_CREDITO).debit());
        assertAmount("11900", line(entry, AccountConstants.PROVEEDORES_NACIONALES).credit());
    }

    @Test
    void notaDeCreditoDeCompra_reversaElAsiento() {
        Invoice invoice = doc(InvoiceType.NOTA_CREDITO_ELECTRONICA, TransactionType.PURCHASE, "Proveedor X",
                "1000", "190", "1190", "0");

        AccountingEntry entry = record(invoice);

        assertAmount("1190", line(entry, AccountConstants.PROVEEDORES_NACIONALES).debit());
        assertAmount("190", line(entry, AccountConstants.IVA_CREDITO).credit());
        assertAmount("1000", line(entry, AccountConstants.EXISTENCIAS_POR_CLASIFICAR).credit());
    }

    @Test
    void guiaDeDespacho_noGeneraAsiento() {
        Invoice invoice = doc(InvoiceType.GUIA_DESPACHO_ELECTRONICA, TransactionType.SALE, "Cliente SpA", "1000",
                "190", "1190", "0");
        when(invoiceRepository.findById(invoice.getId())).thenReturn(Optional.of(invoice));

        listener.handle(new InvoiceCreatedEvent(invoice));

        verifyNoInteractions(accountingEntryService);
    }

    @Test
    void documentoConMontosInconsistentes_seRechazaAlCrearlo() {
        assertThrows(IllegalArgumentException.class, () -> doc(InvoiceType.FACTURA_ELECTRONICA,
                TransactionType.SALE, "Cliente", "1000", "190", "1000", "0"));
        assertThrows(IllegalArgumentException.class, () -> doc(InvoiceType.FACTURA_ELECTRONICA,
                TransactionType.SALE, "Cliente", "-1000", "190", "1190", "0"));
        assertThrows(IllegalArgumentException.class, () -> doc(InvoiceType.FACTURA_ELECTRONICA,
                TransactionType.PURCHASE, "Proveedor", "1000", "190", "1190", "2000"));
    }

    @Test
    void codigosDeBoleta_siguenLaTablaDelSii() {
        assertEquals(39, InvoiceType.BOLETA_ELECTRONICA.getCode());
        assertEquals(41, InvoiceType.BOLETA_EXENTA_ELECTRONICA.getCode());
        assertEquals(InvoiceType.BOLETA_ELECTRONICA, InvoiceType.fromCode(39));
        // Filas antiguas guardadas con 58 se siguen leyendo como boleta.
        assertEquals(InvoiceType.BOLETA_ELECTRONICA, InvoiceType.fromCode(58));
    }
}
