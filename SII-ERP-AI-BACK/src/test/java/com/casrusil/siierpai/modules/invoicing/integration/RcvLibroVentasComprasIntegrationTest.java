package com.casrusil.siierpai.modules.invoicing.integration;

import com.casrusil.siierpai.modules.accounting.domain.model.F29Report;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.F29CalculatorService;
import com.casrusil.siierpai.modules.accounting.infrastructure.seed.ChileanChartOfAccountsSeeder;
import com.casrusil.siierpai.modules.integration_sii.domain.model.RcvData;
import com.casrusil.siierpai.modules.integration_sii.domain.model.SiiToken;
import com.casrusil.siierpai.modules.integration_sii.domain.port.in.DownloadRcvUseCase;
import com.casrusil.siierpai.modules.integration_sii.domain.port.out.SiiSoapPort;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.test.BaseIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * D9 contra PostgreSQL real: la sincronización del RCV registra el libro de ventas como
 * ventas y el de compras como compras, cada una con su asiento, y el F29 del período
 * cuenta el IVA de la venta como débito y el de la compra como crédito.
 */
class RcvLibroVentasComprasIntegrationTest extends BaseIntegrationTest {

    private static final LocalDate DATE = LocalDate.of(2026, 11, 5);

    @MockBean private SiiSoapPort siiSoapPort;
    @Autowired private DownloadRcvUseCase downloadRcv;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private F29CalculatorService f29;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private AccountRepository accountRepository;

    @Test
    void ventaYCompraSincronizadasQuedanEnSuLibroConSuAsiento_yElF29LasSeparan() throws Exception {
        String ownRut = randomRut();
        CompanyId company = newCompany(ownRut);
        // Como al crear una empresa (CompanyCreatedListener): los dos libros se procesan en
        // paralelo y, sin plan de cuentas, cada uno lo sembraría por su cuenta.
        ChileanChartOfAccountsSeeder.seedAccountsForCompany(company, accountRepository);
        RcvData venta = new RcvData(33, 9001L, "96555444-3", "Cliente Ltda", DATE,
                new BigDecimal("238000"), new BigDecimal("200000"), new BigDecimal("38000"), "REGISTRO");
        RcvData compra = new RcvData(33, 9001L, "76123456-7", "Proveedor SpA", DATE,
                new BigDecimal("119000"), new BigDecimal("100000"), new BigDecimal("19000"), "REGISTRO");
        when(siiSoapPort.getRcv(any(), anyString(), anyString(), eq(false))).thenReturn(List.of(venta));
        when(siiSoapPort.getRcv(any(), anyString(), anyString(), eq(true))).thenReturn(List.of(compra));
        SiiToken token = mock(SiiToken.class);

        downloadRcv.downloadSalesRegister(token, company, ownRut, "2026-11");
        downloadRcv.downloadPurchaseRegister(token, company, ownRut, "2026-11");
        waitForEntries(company, 2);

        Map<String, Object> sale = jdbc.queryForMap("select * from invoicing.invoices where company_id = ? "
                + "and transaction_type = 'SALE'", company.value());
        assertEquals(ownRut, sale.get("issuer_rut"));
        assertEquals("96555444-3", sale.get("receiver_rut"));
        assertEquals("Cliente Ltda", sale.get("receiver_name"));
        Map<String, Object> purchase = jdbc.queryForMap("select * from invoicing.invoices where company_id = ? "
                + "and transaction_type = 'PURCHASE'", company.value());
        assertEquals("76123456-7", purchase.get("issuer_rut"));
        assertEquals(ownRut, purchase.get("receiver_rut"));

        // Asiento de venta: IVA débito al haber. Asiento de compra: IVA crédito al debe.
        assertEquals(0, new BigDecimal("38000").compareTo(line(company, sale.get("id"), "210401", "credit")));
        assertEquals(0, new BigDecimal("238000").compareTo(line(company, sale.get("id"), "110501", "debit")));
        assertEquals(0, new BigDecimal("19000").compareTo(line(company, purchase.get("id"), "110801", "debit")));
        assertEquals("SALE", jdbc.queryForObject("select type from accounting.accounting_entries "
                + "where source_document_id = ?", String.class, sale.get("id")));

        F29Report report = f29.calculateF29(company, YearMonth.from(DATE));
        assertEquals(0, new BigDecimal("38000").compareTo(report.vatDebit()), "IVA débito: " + report);
        assertEquals(0, new BigDecimal("19000").compareTo(report.vatCredit()), "IVA crédito: " + report);
    }

    private BigDecimal line(CompanyId company, Object invoiceId, String account, String column) {
        return jdbc.queryForObject("select coalesce(sum(l." + column + "), 0) from accounting.accounting_entry_lines l "
                + "join accounting.accounting_entries e on e.id = l.entry_id "
                + "where e.company_id = ? and e.source_document_id = ? and l.account_code = ?",
                BigDecimal.class, company.value(), invoiceId, account);
    }

    private void waitForEntries(CompanyId company, int expected) throws Exception {
        for (int i = 0; i < 150; i++) {
            Integer n = jdbc.queryForObject("select count(*) from accounting.accounting_entries "
                    + "where company_id = ? and source_document_id is not null", Integer.class, company.value());
            if (n != null && n >= expected) {
                return;
            }
            Thread.sleep(100);
        }
        fail("No se registraron los documentos del RCV con su asiento: " + jdbc.queryForList(
                "select * from invoicing.processing_errors where company_id = ?", company.value()));
    }

    private CompanyId newCompany(String rut) {
        Company company = new Company(CompanyId.generate(), rut, "Empresa D9 SpA",
                "d9-" + UUID.randomUUID() + "@example.com", true, java.time.Instant.now(), "Av. Prueba 1", null,
                "+56 2 2222 3333", null, true, "Comercio", "475201", "Santiago");
        return companyRepository.save(company).getId();
    }

    private static String randomRut() {
        int body = ThreadLocalRandom.current().nextInt(60_000_000, 79_999_999);
        int sum = 0, factor = 2;
        for (int n = body; n > 0; n /= 10) {
            sum += (n % 10) * factor;
            factor = factor == 7 ? 2 : factor + 1;
        }
        int dv = 11 - (sum % 11);
        return body + "-" + (dv == 11 ? "0" : dv == 10 ? "K" : String.valueOf(dv));
    }
}
