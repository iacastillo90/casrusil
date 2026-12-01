package com.casrusil.siierpai.modules.accounting.application.service;

import com.casrusil.siierpai.modules.accounting.application.service.DocumentAccountingService.Outcome;
import com.casrusil.siierpai.modules.accounting.application.service.DocumentAccountingService.Trigger;
import com.casrusil.siierpai.modules.accounting.domain.model.Account;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountConstants;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountType;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryService;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DocumentAccountingServiceTest {

    @InjectMocks private DocumentAccountingService service;
    @Mock private AccountingEntryService accountingEntryService;
    @Mock private AccountingEntryRepository accountingEntryRepository;
    @Mock private AccountRepository accountRepository;
    @Mock private F29AlertService f29AlertService;

    private final CompanyId companyId = CompanyId.random();

    @BeforeEach
    void accountsExist() {
        when(accountRepository.findByCode(any(), anyString())).thenAnswer(inv -> Optional.of(
                new Account(companyId, inv.getArgument(1), "x", AccountType.ASSET, "x")));
    }

    @Test
    void ventaImportada_debeClientesHaberIvaYVentas() {
        Invoice invoice = invoice(TransactionType.SALE, InvoiceType.FACTURA_ELECTRONICA, 1000, 190, 1190);

        assertThat(service.account(invoice, Trigger.REGISTERED)).isEqualTo(Outcome.CREATED);

        AccountingEntry entry = captureEntry();
        assertThat(entry.getReferenceType()).isEqualTo("INVOICE");
        assertThat(entry.getReferenceId()).isEqualTo(String.valueOf(invoice.getFolio()));
        assertThat(entry.getSourceDocumentId()).isEqualTo(invoice.getId());
        Map<String, AccountingEntryLine> lines = byAccount(entry);
        assertThat(lines.get(AccountConstants.CLIENTES_NACIONALES).debit()).isEqualByComparingTo("1190");
        assertThat(lines.get(AccountConstants.IVA_DEBITO).credit()).isEqualByComparingTo("190");
        assertThat(lines.get(AccountConstants.VENTAS_NACIONALES).credit()).isEqualByComparingTo("1000");
        verify(f29AlertService).registerIfPeriodClosed(invoice);
    }

    @Test
    void compra_debeNetoEIvaCreditoHaberProveedores() {
        Invoice invoice = invoice(TransactionType.PURCHASE, InvoiceType.FACTURA_ELECTRONICA, 1000, 190, 1190);

        service.account(invoice, Trigger.REGISTERED);

        Map<String, AccountingEntryLine> lines = byAccount(captureEntry());
        assertThat(lines.get(AccountConstants.PROVEEDORES_NACIONALES).credit()).isEqualByComparingTo("1190");
        assertThat(lines.get(AccountConstants.IVA_CREDITO).debit()).isEqualByComparingTo("190");
        assertThat(lines.get(AccountConstants.EXISTENCIAS_POR_CLASIFICAR).debit()).isEqualByComparingTo("1000");
    }

    @Test
    void documentoYaContabilizado_noSeDuplica() {
        Invoice invoice = invoice(TransactionType.SALE, InvoiceType.FACTURA_ELECTRONICA, 1000, 190, 1190);
        when(accountingEntryRepository.existsBySourceDocument(companyId, invoice.getId())).thenReturn(true);

        assertThat(service.account(invoice, Trigger.SII_ACCEPTED)).isEqualTo(Outcome.ALREADY_ACCOUNTED);
        verify(accountingEntryService, never()).recordEntry(any());
    }

    @Test
    void notaDeCreditoDeCompra_invierteElAsiento() {
        Invoice invoice = invoice(TransactionType.PURCHASE, InvoiceType.NOTA_CREDITO_ELECTRONICA, 1000, 190, 1190);

        service.account(invoice, Trigger.REGISTERED);

        Map<String, AccountingEntryLine> lines = byAccount(captureEntry());
        assertThat(lines.get(AccountConstants.PROVEEDORES_NACIONALES).debit()).isEqualByComparingTo("1190");
        assertThat(lines.get(AccountConstants.IVA_CREDITO).credit()).isEqualByComparingTo("190");
    }

    @Test
    void facturaExenta_vaAVentasExentasSinIva() {
        Invoice invoice = invoice(TransactionType.SALE, InvoiceType.FACTURA_NO_AFECTA_O_EXENTA_ELECTRONICA, 500, 0,
                500);

        service.account(invoice, Trigger.REGISTERED);

        Map<String, AccountingEntryLine> lines = byAccount(captureEntry());
        assertThat(lines).doesNotContainKey(AccountConstants.IVA_DEBITO);
        assertThat(lines.get(AccountConstants.VENTAS_EXENTAS).credit()).isEqualByComparingTo("500");
    }

    @Test
    void guiaDeDespacho_noGeneraAsiento() {
        Invoice invoice = invoice(TransactionType.SALE, InvoiceType.GUIA_DESPACHO_ELECTRONICA, 1000, 190, 1190);

        assertThat(service.account(invoice, Trigger.REGISTERED)).isEqualTo(Outcome.NOT_ACCOUNTABLE);
        verify(accountingEntryService, never()).recordEntry(any());
    }

    @Test
    void netoMasIvaMayorQueTotal_noInventaAsiento() {
        Invoice invoice = invoice(TransactionType.SALE, InvoiceType.FACTURA_ELECTRONICA, 1000, 190, 1000);

        assertThat(service.account(invoice, Trigger.REGISTERED)).isEqualTo(Outcome.INVALID_AMOUNTS);
        verify(accountingEntryService, never()).recordEntry(any());
    }

    private Invoice invoice(TransactionType tx, InvoiceType type, long net, long tax, long total) {
        return Invoice.create(companyId, type, 123L, "76123456-7", "76987654-3", "Contraparte",
                LocalDate.of(2026, 11, 5), BigDecimal.valueOf(net), BigDecimal.valueOf(tax),
                BigDecimal.valueOf(total), BigDecimal.ZERO, BigDecimal.ZERO, Invoice.ORIGIN_SII, tx,
                Collections.emptyList());
    }

    private AccountingEntry captureEntry() {
        ArgumentCaptor<AccountingEntry> captor = ArgumentCaptor.forClass(AccountingEntry.class);
        verify(accountingEntryService).recordEntry(captor.capture());
        return captor.getValue();
    }

    private static Map<String, AccountingEntryLine> byAccount(AccountingEntry entry) {
        return entry.getLines().stream().collect(Collectors.toMap(AccountingEntryLine::accountCode, l -> l));
    }
}
