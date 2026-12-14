package com.casrusil.siierpai.modules.compliance.infrastructure.persistence.query;

import com.casrusil.siierpai.modules.compliance.application.port.out.ClaimablePurchaseQuery;
import com.casrusil.siierpai.modules.compliance.application.service.AcuseReciboAlertService;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

/**
 * V5-02: una sola consulta con las columnas que necesita la alerta, filtrada en la base por
 * empresa, compra, tipo, estado de pago y ventana de emisión. Usa el índice
 * {@code idx_invoices_company_tx_date} (company_id, transaction_type, date).
 */
@Component
public class ClaimablePurchaseJdbcQuery implements ClaimablePurchaseQuery {

    /** 33 factura, 34 exenta, 43 liquidación factura, 46 factura de compra (art. 4 Ley 19.983). */
    static final List<Integer> CLAIMABLE_TYPE_CODES = AcuseReciboAlertService.CLAIMABLE.stream()
            .map(InvoiceType::getCode).sorted().toList();

    private static final String SQL = """
            select type_code, folio, issuer_rut, business_name, date
              from invoicing.invoices
             where company_id = :companyId
               and transaction_type = 'PURCHASE'
               and date between :from and :to
               and type_code in (:types)
               and (payment_status is null or payment_status <> 'PAID')
             order by date, type_code, folio
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public ClaimablePurchaseJdbcQuery(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<ClaimablePurchase> findUnpaidClaimablePurchases(CompanyId companyId, LocalDate from, LocalDate to) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("companyId", companyId.value())
                .addValue("from", from)
                .addValue("to", to)
                .addValue("types", CLAIMABLE_TYPE_CODES);
        return jdbc.query(SQL, params, (rs, n) -> new ClaimablePurchase(
                rs.getInt("type_code"),
                rs.getLong("folio"),
                rs.getString("issuer_rut"),
                rs.getString("business_name"),
                rs.getObject("date", LocalDate.class)));
    }
}
