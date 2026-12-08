package com.casrusil.siierpai.modules.inventory.application.accounting;

import com.casrusil.siierpai.modules.accounting.domain.model.Account;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountType;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryService;
import com.casrusil.siierpai.modules.accounting.infrastructure.seed.ChileanChartOfAccountsSeeder;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/**
 * Registra los asientos que nacen de la operación (venta POS, recepción de una
 * orden de compra) en la misma transacción que el movimiento de stock: si el
 * asiento no se puede crear, la operación completa se revierte.
 *
 * <p>Si a la empresa le falta alguna cuenta, siembra el plan estándar
 * (idempotente) y crea las cuentas operativas que ese plan no trae.</p>
 */
@Component
public class OperationalEntryRecorder {

    /** Mercaderías (inventario valorizado). */
    public static final String MERCADERIAS = "110301";
    /** Existencias por clasificar: lo recibido sin producto del inventario. */
    public static final String EXISTENCIAS_POR_CLASIFICAR = "110399";
    /** Costo de ventas general. */
    public static final String COSTO_VENTAS = "510101";
    /**
     * Facturas por recibir: la deuda con el proveedor nace al recibir la
     * mercadería, antes de que llegue su factura. Propuesta nueva: el plan
     * estándar no la trae, se crea bajo 2101 Proveedores.
     */
    public static final String FACTURAS_POR_RECIBIR = "210110";

    private static final Map<String, Account> OPERATIONAL_ACCOUNTS = Map.of(
            FACTURAS_POR_RECIBIR, new Account(null, null, FACTURAS_POR_RECIBIR, "Facturas por Recibir",
                    AccountType.LIABILITY, "Mercadería recibida cuya factura del proveedor aún no llega", true));

    private final AccountingEntryService accountingEntryService;
    private final AccountRepository accountRepository;

    public OperationalEntryRecorder(AccountingEntryService accountingEntryService,
            AccountRepository accountRepository) {
        this.accountingEntryService = accountingEntryService;
        this.accountRepository = accountRepository;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public AccountingEntry record(AccountingEntry entry) {
        ensureAccounts(entry);
        accountingEntryService.recordEntry(entry);
        return entry;
    }

    private void ensureAccounts(AccountingEntry entry) {
        CompanyId companyId = entry.getCompanyId();
        boolean seeded = false;
        for (var line : entry.getLines()) {
            String code = line.accountCode();
            if (accountRepository.findByCode(companyId, code).isPresent()) {
                continue;
            }
            if (!seeded) {
                ChileanChartOfAccountsSeeder.seedAccountsForCompany(companyId, accountRepository);
                seeded = true;
                if (accountRepository.findByCode(companyId, code).isPresent()) {
                    continue;
                }
            }
            Account template = OPERATIONAL_ACCOUNTS.get(code);
            if (template != null) {
                accountRepository.save(new Account(companyId, template.getCode(), template.getName(),
                        template.getType(), template.getDescription()));
            }
            // Si no es una cuenta conocida, recordEntry responde que no existe.
        }
    }
}
