package com.casrusil.siierpai.modules.compliance.infrastructure.persistence.query;

import com.casrusil.siierpai.modules.compliance.application.port.out.ClaimablePurchaseQuery.ClaimablePurchase;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.test.BaseIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** V5-02: la consulta acotada aplica en PostgreSQL los mismos filtros que antes se hacían en memoria. */
class ClaimablePurchaseJdbcQueryIntegrationTest extends BaseIntegrationTest {

    @Autowired private ClaimablePurchaseJdbcQuery query;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void soloComprasReclamablesNoPagadasDeLaEmpresaEnLaVentana() {
        CompanyId company = CompanyId.random();
        CompanyId other = CompanyId.random();
        LocalDate from = LocalDate.parse("2026-11-30");
        LocalDate to = LocalDate.parse("2026-12-03");

        insert(company, 33, 5002, "2026-12-03", "PURCHASE", "PENDING", "Proveedor Sur SA"); // borde final
        insert(company, 46, 4990, "2026-11-30", "PURCHASE", null, null);                    // borde inicial, sin estado
        insert(company, 34, 5001, "2026-12-01", "PURCHASE", "CANCELLED", " ");
        insert(company, 43, 5000, "2026-12-01", "PURCHASE", "OVERDUE", "Liquidaciones Ltda");
        insert(company, 33, 4999, "2026-11-29", "PURCHASE", "PENDING", "Fuera de plazo");   // ya aceptada
        insert(company, 33, 5003, "2026-12-04", "PURCHASE", "PENDING", "Aún no se avisa");
        insert(company, 33, 5004, "2026-12-02", "PURCHASE", "PAID", "Pagada");
        insert(company, 61, 70, "2026-12-02", "PURCHASE", "PENDING", "Nota de crédito");
        insert(company, 39, 71, "2026-12-02", "PURCHASE", "PENDING", "Boleta");
        insert(company, 33, 101, "2026-12-02", "SALE", "PENDING", "Venta");
        insert(other, 33, 5001, "2026-12-02", "PURCHASE", "PENDING", "Otra empresa");

        List<ClaimablePurchase> rows = query.findUnpaidClaimablePurchases(company, from, to);

        assertThat(rows).containsExactly(
                new ClaimablePurchase(46, 4990, "79444444-7", null, LocalDate.parse("2026-11-30")),
                new ClaimablePurchase(34, 5001, "79444444-7", " ", LocalDate.parse("2026-12-01")),
                new ClaimablePurchase(43, 5000, "79444444-7", "Liquidaciones Ltda", LocalDate.parse("2026-12-01")),
                new ClaimablePurchase(33, 5002, "79444444-7", "Proveedor Sur SA", LocalDate.parse("2026-12-03")));
        assertThat(query.findUnpaidClaimablePurchases(other, from, to)).extracting(ClaimablePurchase::businessName)
                .containsExactly("Otra empresa");
    }

    @Test
    void losTiposReclamablesSonLosDeLaLey19983() {
        assertThat(ClaimablePurchaseJdbcQuery.CLAIMABLE_TYPE_CODES).containsExactly(33, 34, 43, 46);
    }

    private void insert(CompanyId company, int type, long folio, String date, String tx, String status, String name) {
        jdbc.update("insert into invoicing.invoices (id, company_id, type_code, folio, issuer_rut, receiver_rut, "
                        + "business_name, date, total_amount, transaction_type, payment_status) "
                        + "values (?,?,?,?,?,?,?,?,?,?,?)",
                UUID.randomUUID(), company.value(), type, folio, "79444444-7", "76111111-6", name,
                Date.valueOf(LocalDate.parse(date)), new BigDecimal("1190000"), tx, status);
    }
}
