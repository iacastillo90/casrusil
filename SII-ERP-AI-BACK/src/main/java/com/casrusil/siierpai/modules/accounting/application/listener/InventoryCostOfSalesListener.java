package com.casrusil.siierpai.modules.accounting.application.listener;

import com.casrusil.siierpai.modules.accounting.domain.model.Account;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountConstants;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountType;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryBuilder;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryService;
import com.casrusil.siierpai.shared.domain.event.StockMovedEvent;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Costo de ventas automático: cada salida de bodega rebaja las existencias al costo promedio
 * ponderado y carga el costo de ventas, en el mismo período del movimiento.
 *
 * <pre>
 * Debe  510101 Costo de ventas      cantidad × costo promedio
 *   Haber 110301 Mercaderías        cantidad × costo promedio
 * </pre>
 *
 * No lleva IVA ni entra al F29: es un traspaso interno de costo. Es idempotente por movimiento
 * (referencia INVENTORY_COGS/id) y corre en la transacción del movimiento: si el período contable
 * está cerrado, la salida de bodega se revierte junto con el asiento.
 */
@Component
public class InventoryCostOfSalesListener {

    public static final String REFERENCE_TYPE = "INVENTORY_COGS";

    private static final Logger log = LoggerFactory.getLogger(InventoryCostOfSalesListener.class);

    private final AccountingEntryService accountingEntryService;
    private final AccountingEntryRepository accountingEntryRepository;
    private final AccountRepository accountRepository;

    public InventoryCostOfSalesListener(AccountingEntryService accountingEntryService,
            AccountingEntryRepository accountingEntryRepository, AccountRepository accountRepository) {
        this.accountingEntryService = accountingEntryService;
        this.accountingEntryRepository = accountingEntryRepository;
        this.accountRepository = accountRepository;
    }

    @EventListener
    public void handle(StockMovedEvent event) {
        if (!"OUT".equals(event.movementType()) || event.movementId() == null) {
            return;
        }
        BigDecimal cost = event.totalAmount() == null ? BigDecimal.ZERO
                : event.totalAmount().setScale(0, RoundingMode.HALF_UP);
        if (cost.signum() <= 0) {
            log.warn("Salida de bodega {} sin costo promedio: no genera costo de ventas", event.movementId());
            return;
        }
        CompanyId companyId = CompanyId.of(UUID.fromString(event.companyId()));
        String referenceId = String.valueOf(event.movementId());
        if (accountingEntryRepository.existsByReference(companyId, REFERENCE_TYPE, referenceId)) {
            return;
        }
        ensureAccounts(companyId);

        AccountingEntryBuilder builder = new AccountingEntryBuilder();
        builder.addLine(AccountConstants.COSTO_VENTAS, "Costo de ventas", cost, BigDecimal.ZERO);
        builder.addLine(AccountConstants.EXISTENCIAS, "Mercaderías", BigDecimal.ZERO, cost);

        String product = event.productName() != null ? event.productName() : "producto " + event.productId();
        String description = "Costo de ventas: " + event.quantity().stripTrailingZeros().toPlainString()
                + " u. de " + product
                + (event.referenceDocument() != null ? " (" + event.referenceDocument() + ")" : "");
        LocalDate date = event.movementDate() != null ? event.movementDate().toLocalDate() : LocalDate.now();

        accountingEntryService.recordEntry(new AccountingEntry(
                companyId,
                date,
                description,
                referenceId,
                REFERENCE_TYPE,
                null,
                null,
                "INVENTARIO",
                event.referenceDocument() != null ? event.referenceDocument() : referenceId,
                "POSTED",
                builder.build(),
                EntryType.NORMAL));
        log.info("Salida de bodega {} contabilizada: costo de ventas {}", event.movementId(), cost);
    }

    private void ensureAccounts(CompanyId companyId) {
        create(companyId, "1103", "Existencias", AccountType.ASSET, "Inventarios de la empresa");
        create(companyId, AccountConstants.EXISTENCIAS, "Mercaderías", AccountType.ASSET,
                "Mercaderías para la venta, al costo promedio ponderado");
        create(companyId, "5101", "Costo de Ventas", AccountType.EXPENSE, "Costo de lo vendido");
        create(companyId, AccountConstants.COSTO_VENTAS, "Costo de Ventas General", AccountType.EXPENSE,
                "Costo de las mercaderías vendidas");
    }

    private void create(CompanyId companyId, String code, String name, AccountType type, String description) {
        if (accountRepository.findByCode(companyId, code).isEmpty()) {
            accountRepository.save(new Account(companyId, code, name, type, description));
        }
    }
}
