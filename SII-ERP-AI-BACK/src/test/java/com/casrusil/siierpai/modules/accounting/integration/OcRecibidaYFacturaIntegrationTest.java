package com.casrusil.siierpai.modules.accounting.integration;

import com.casrusil.siierpai.modules.accounting.application.service.PartnerLedgerService;
import com.casrusil.siierpai.modules.accounting.domain.dto.PartnerSummaryDTO;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.F29Report;
import com.casrusil.siierpai.modules.accounting.domain.model.PartnerType;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.F29CalculatorService;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.CreateInvoiceUseCase;
import com.casrusil.siierpai.modules.procurement.domain.model.PurchaseOrder;
import com.casrusil.siierpai.modules.procurement.domain.model.PurchaseOrderLine;
import com.casrusil.siierpai.modules.procurement.domain.port.in.PurchaseOrderUseCase;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import com.casrusil.siierpai.shared.test.BaseIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pendiente de B3 (PR #56): al recibir una orden de compra se debita la mercadería
 * contra 210110 Facturas por recibir. Cuando llega la factura del mismo proveedor,
 * su neto debe saldar 210110 y no volver a cargar existencias: si no, el stock y la
 * deuda con el proveedor quedan duplicados.
 */
@Transactional
class OcRecibidaYFacturaIntegrationTest extends BaseIntegrationTest {

    private static final String PROVEEDOR = "79444444-7";

    @Autowired private CompanyRepository companyRepository;
    @Autowired private PurchaseOrderUseCase purchaseOrderUseCase;
    @Autowired private CreateInvoiceUseCase createInvoiceUseCase;
    @Autowired private AccountingEntryRepository entryRepository;
    @Autowired private PartnerLedgerService partnerLedgerService;
    @Autowired private F29CalculatorService f29CalculatorService;

    private CompanyId company;
    private String ownRut;

    @BeforeEach
    void seed() {
        String stamp = UUID.randomUUID().toString().substring(0, 8);
        ownRut = "76222222-" + stamp.charAt(0);
        company = companyRepository.save(Company.create(ownRut, "Comercial OC " + stamp,
                "oc-" + stamp + "@example.com")).getId();
    }

    @Test
    void facturaDeProveedorConOcRecibida_saldaFacturasPorRecibirSinDuplicar() {
        LocalDate today = LocalDate.now();
        CompanyContext.runInCompanyContext(company, () -> {
            receiveOrder(140_000); // 50 × 2.800
            purchase(9001, today, 140_000, 26_600, 166_600);
        });

        // 210110 queda en cero; existencias por clasificar se cargó una sola vez.
        assertThat(balance("210110")).isEqualByComparingTo("0");
        assertThat(balance("110399")).isEqualByComparingTo("140000");
        // La deuda documentada con el proveedor es la factura: 166.600, no 306.600.
        PartnerSummaryDTO supplier = partnerLedgerService.getSummaries(company, PartnerType.SUPPLIER).get(0);
        assertThat(supplier.rut()).isEqualTo(PROVEEDOR);
        assertThat(supplier.totalDebt()).isEqualByComparingTo("166600");
        // El F29 sigue contando la compra (neto 140.000, IVA crédito 26.600).
        F29Report f29 = f29CalculatorService.calculateF29(company, YearMonth.from(today));
        assertThat(f29.totalPurchasesTaxable()).isEqualByComparingTo("140000");
        assertThat(f29.vatCredit()).isEqualByComparingTo("26600");
    }

    @Test
    void facturaMayorQueLoRecibido_soloSaldaLoPendiente() {
        LocalDate today = LocalDate.now();
        CompanyContext.runInCompanyContext(company, () -> {
            receiveOrder(100_000);
            purchase(9002, today, 150_000, 28_500, 178_500);
        });

        assertThat(balance("210110")).isEqualByComparingTo("0");
        // 100.000 recibidos por la OC + 50.000 de la factura que no venían en ella.
        assertThat(balance("110399")).isEqualByComparingTo("150000");
    }

    @Test
    void facturaSinOc_vaAExistenciasPorClasificarComoAntes() {
        CompanyContext.runInCompanyContext(company, () -> purchase(9003, LocalDate.now(), 10_000, 1_900, 11_900));

        assertThat(balance("110399")).isEqualByComparingTo("10000");
        assertThat(balance("210110")).isEqualByComparingTo("0");
    }

    private void receiveOrder(long net) {
        PurchaseOrder po = purchaseOrderUseCase.createPurchaseOrder(company, PROVEEDOR, "Proveedor Sur SA",
                LocalDate.now().plusDays(3), List.of(new PurchaseOrderLine(UUID.randomUUID(), null, "Insumos varios",
                        BigDecimal.ONE, BigDecimal.valueOf(net))));
        purchaseOrderUseCase.markAsSent(po.getId());
        purchaseOrderUseCase.markAsReceived(po.getId());
    }

    private void purchase(long folio, LocalDate date, long net, long tax, long total) {
        createInvoiceUseCase.createInvoice(Invoice.create(company, InvoiceType.FACTURA_ELECTRONICA, folio,
                PROVEEDOR, ownRut, "Proveedor Sur SA", date, BigDecimal.valueOf(net), BigDecimal.valueOf(tax),
                BigDecimal.valueOf(total), BigDecimal.ZERO, BigDecimal.ZERO, Invoice.ORIGIN_SII,
                TransactionType.PURCHASE, Collections.emptyList()));
    }

    /** Saldo deudor (debe − haber) de una cuenta en todos los asientos de la empresa. */
    private BigDecimal balance(String account) {
        BigDecimal b = BigDecimal.ZERO;
        for (AccountingEntry e : entryRepository.findByCompanyId(company)) {
            for (AccountingEntryLine l : e.getLines()) {
                if (account.equals(l.accountCode())) {
                    b = b.add(l.debit()).subtract(l.credit());
                }
            }
        }
        return b;
    }
}
