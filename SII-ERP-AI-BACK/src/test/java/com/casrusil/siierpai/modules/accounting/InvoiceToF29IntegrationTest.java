package com.casrusil.siierpai.modules.accounting;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountConstants;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.F29Report;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.F29CalculatorService;
import com.casrusil.siierpai.modules.accounting.domain.service.PeriodClosingService;
import com.casrusil.siierpai.modules.accounting.infrastructure.seed.ChileanChartOfAccountsSeeder;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.CreateInvoiceUseCase;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import com.casrusil.siierpai.shared.test.BaseIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Recorrido completo contra PostgreSQL real: documento tributario → asiento automático → F29,
 * y el cierre de período bloqueando documentos con fecha de un mes cerrado.
 */
class InvoiceToF29IntegrationTest extends BaseIntegrationTest {

    private static final YearMonth PERIOD = YearMonth.of(2025, 4);

    @Autowired
    private CreateInvoiceUseCase createInvoiceUseCase;
    @Autowired
    private InvoiceRepository invoiceRepository;
    @Autowired
    private AccountingEntryRepository accountingEntryRepository;
    @Autowired
    private AccountRepository accountRepository;
    @Autowired
    private F29CalculatorService f29CalculatorService;
    @Autowired
    private PeriodClosingService periodClosingService;

    private CompanyId companyId;

    @BeforeEach
    void setUp() {
        companyId = new CompanyId(UUID.randomUUID());
        ChileanChartOfAccountsSeeder.seedAccountsForCompany(companyId, accountRepository);
    }

    private <T> T asCompany(Callable<T> action) throws Exception {
        return ScopedValueRunner.call(companyId, action);
    }

    private Invoice doc(InvoiceType type, TransactionType tx, long folio, LocalDate date, String net, String tax,
            String total) {
        String issuer = tx == TransactionType.SALE ? "76123456-0" : "77111222-3";
        String receiver = tx == TransactionType.SALE ? "77111222-3" : "76123456-0";
        return Invoice.create(companyId, type, folio, issuer, receiver, "Contraparte SpA", date,
                new BigDecimal(net), new BigDecimal(tax), new BigDecimal(total), BigDecimal.ZERO, BigDecimal.ZERO,
                "SII", tx, Collections.emptyList());
    }

    @Test
    void ventasComprasYNotasDeCredito_llegamAlF29ConLosMontosCorrectos() throws Exception {
        LocalDate day = PERIOD.atDay(10);
        asCompany(() -> {
            createInvoiceUseCase.createInvoice(doc(InvoiceType.FACTURA_ELECTRONICA, TransactionType.SALE, 1, day,
                    "100000", "19000", "119000"));
            createInvoiceUseCase.createInvoice(doc(InvoiceType.FACTURA_NO_AFECTA_O_EXENTA_ELECTRONICA,
                    TransactionType.SALE, 2, day, "0", "0", "50000"));
            createInvoiceUseCase.createInvoice(doc(InvoiceType.NOTA_CREDITO_ELECTRONICA, TransactionType.SALE, 3,
                    day, "10000", "1900", "11900"));
            createInvoiceUseCase.createInvoice(doc(InvoiceType.FACTURA_ELECTRONICA, TransactionType.PURCHASE, 77,
                    day, "40000", "7600", "47600"));
            return null;
        });

        List<AccountingEntry> entries = accountingEntryRepository.findByCompanyIdAndEntryDateBetween(companyId,
                PERIOD.atDay(1), PERIOD.atEndOfMonth());
        assertEquals(4, entries.size(), "un asiento por documento");
        entries.forEach(e -> assertEquals("INVOICE", e.getReferenceType()));

        F29Report report = f29CalculatorService.calculateF29(companyId, PERIOD);

        assertAmount("17100", report.vatDebit()); // 19.000 - 1.900 de la nota de crédito
        assertAmount("7600", report.vatCredit());
        assertAmount("90000", report.totalSalesTaxable());
        assertAmount("50000", report.totalSalesExempt());
        // Con ventas exentas se aplica proporcionalidad: 90.000 / 140.000 = 0,6429 sobre 7.600 = 4.886.
        assertAmount("12214", report.vatPayable());
        // PPM sobre ingresos brutos (90.000 + 50.000): abril de 2025 es anterior a la rebaja, 0,25 %.
        assertAmount("140000", report.ppmBase());
        assertAmount("350", report.ppmAmount());
    }

    @Test
    void notaDeCreditoSobreUnMesCerrado_seDeclaraEnElMesEnQueSeEmite() throws Exception {
        YearMonth closed = YearMonth.of(2025, 2);
        YearMonth current = closed.plusMonths(1);
        asCompany(() -> createInvoiceUseCase.createInvoice(doc(InvoiceType.FACTURA_ELECTRONICA,
                TransactionType.SALE, 30, closed.atDay(10), "100000", "19000", "119000")));
        periodClosingService.closePeriod(companyId, closed, new UserId(UUID.randomUUID()));

        // La nota de crédito anula parte de la factura de febrero, pero se emite en marzo.
        asCompany(() -> createInvoiceUseCase.createInvoice(doc(InvoiceType.NOTA_CREDITO_ELECTRONICA,
                TransactionType.SALE, 31, current.atDay(5), "20000", "3800", "23800")));

        // Febrero queda como se declaró; la rebaja va al F29 de marzo.
        assertAmount("19000", f29CalculatorService.calculateF29(companyId, closed).vatDebit());
        F29Report marzo = f29CalculatorService.calculateF29(companyId, current);
        assertAmount("-3800", marzo.vatDebit().negate().negate());
        assertAmount("-20000", marzo.totalSalesTaxable());
    }

    @Test
    void mismoDocumentoNoSeContabilizaDosVeces() throws Exception {
        Invoice invoice = doc(InvoiceType.FACTURA_ELECTRONICA, TransactionType.SALE, 10, PERIOD.atDay(3), "1000",
                "190", "1190");
        asCompany(() -> createInvoiceUseCase.createInvoice(invoice));

        assertThrows(Exception.class, () -> asCompany(() -> createInvoiceUseCase.createInvoice(invoice)));

        assertTrue(accountingEntryRepository.existsByReference(companyId, "INVOICE", invoice.getId().toString()));
        assertEquals(1, accountingEntryRepository.findByCompanyIdAndEntryDateBetween(companyId, PERIOD.atDay(1),
                PERIOD.atEndOfMonth()).size());
    }

    @Test
    void periodoCerrado_rechazaDocumentosConEsaFechaYNoLosGuarda() throws Exception {
        YearMonth closed = YearMonth.of(2025, 1);
        asCompany(() -> createInvoiceUseCase.createInvoice(doc(InvoiceType.FACTURA_ELECTRONICA,
                TransactionType.SALE, 20, closed.atDay(15), "1000", "190", "1190")));

        periodClosingService.closePeriod(companyId, closed, new UserId(UUID.randomUUID()));

        // El cierre saldó ventas contra la utilidad del ejercicio y quedó con fecha de fin de mes.
        List<AccountingEntry> entries = accountingEntryRepository.findByCompanyIdAndEntryDateBetween(companyId,
                closed.atDay(1), closed.atEndOfMonth());
        AccountingEntry closing = entries.stream().filter(e -> "PERIOD_CLOSING".equals(e.getReferenceType()))
                .findFirst().orElseThrow();
        assertEquals(closed.atEndOfMonth(), closing.getEntryDate());
        assertTrue(closing.getLines().stream().anyMatch(l -> l.accountCode().equals(
                AccountConstants.UTILIDAD_DEL_EJERCICIO) && l.credit().compareTo(new BigDecimal("1000")) == 0));

        // El F29 del mes cerrado sigue mostrando las ventas: el cierre no es una venta.
        assertAmount("1000", f29CalculatorService.calculateF29(companyId, closed).totalSalesTaxable());

        Invoice late = doc(InvoiceType.FACTURA_ELECTRONICA, TransactionType.SALE, 21, closed.atDay(20), "500", "95",
                "595");
        assertThrows(IllegalStateException.class, () -> asCompany(() -> createInvoiceUseCase.createInvoice(late)));
        assertTrue(invoiceRepository.findById(late.getId()).isEmpty(),
                "si el asiento no se puede registrar, el documento tampoco queda guardado");
    }

    private static void assertAmount(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), "esperado " + expected + " y fue " + actual);
    }

    /** Ejecuta una acción con la empresa en el contexto, como lo hace el filtro de seguridad. */
    private static final class ScopedValueRunner {
        static <T> T call(CompanyId companyId, Callable<T> action) throws Exception {
            try {
                return ScopedValue.where(CompanyContext.COMPANY_ID, companyId).call(action::call);
            } catch (Exception e) {
                throw e;
            } catch (Throwable t) {
                throw new RuntimeException(t);
            }
        }
    }
}
