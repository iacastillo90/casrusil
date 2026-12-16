package com.casrusil.siierpai.modules.accounting.application.listener;

import com.casrusil.siierpai.modules.accounting.domain.model.Account;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountType;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryBuilder;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryService;
import com.casrusil.siierpai.shared.domain.event.PayrollPeriodClosedEvent;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Centraliza la nómina del mes al cerrar el período de remuneraciones.
 *
 * <pre>
 * Debe  520101 Sueldos                          imponible + no imponible
 * Debe  520102 Leyes sociales (aporte empleador) SIS, reforma, cesantía, mutual
 *   Haber 210701 Remuneraciones por pagar        líquido
 *   Haber 210702 Cotizaciones previsionales      AFP + salud + AFC trabajador + aportes empleador
 *   Haber 210501 Impuesto único por pagar        impuesto único retenido (F29, código 48)
 * </pre>
 *
 * Es idempotente por período (referencia PAYROLL/periodId) y corre dentro de la transacción del
 * cierre: si el asiento no se puede registrar (período contable cerrado, no cuadra) el cierre de
 * la nómina se revierte. Las cuentas que falten en empresas antiguas se crean al vuelo.
 */
@Component
public class PayrollAccountingListener {

    public static final String REFERENCE_TYPE = "PAYROLL";

    static final String WAGES = "520101";
    static final String EMPLOYER_CONTRIBUTIONS = "520102";
    static final String WAGES_PAYABLE = "210701";
    static final String CONTRIBUTIONS_PAYABLE = "210702";
    static final String SINGLE_TAX_PAYABLE = "210501";

    private static final Logger log = LoggerFactory.getLogger(PayrollAccountingListener.class);

    private final AccountingEntryService accountingEntryService;
    private final AccountingEntryRepository accountingEntryRepository;
    private final AccountRepository accountRepository;

    public PayrollAccountingListener(AccountingEntryService accountingEntryService,
            AccountingEntryRepository accountingEntryRepository, AccountRepository accountRepository) {
        this.accountingEntryService = accountingEntryService;
        this.accountingEntryRepository = accountingEntryRepository;
        this.accountRepository = accountRepository;
    }

    @EventListener
    public void handle(PayrollPeriodClosedEvent event) {
        CompanyId companyId = CompanyId.of(UUID.fromString(event.companyId()));
        String referenceId = String.valueOf(event.periodId());
        if (accountingEntryRepository.existsByReference(companyId, REFERENCE_TYPE, referenceId)) {
            log.info("La nómina {} ya estaba contabilizada", event.period());
            return;
        }
        ensurePayrollAccounts(companyId);

        BigDecimal wages = nz(event.taxableIncome()).add(nz(event.nonTaxableIncome()));
        BigDecimal employer = nz(event.employerContributions());
        BigDecimal contributions = nz(event.afp()).add(nz(event.health()))
                .add(nz(event.workerUnemployment())).add(employer);

        AccountingEntryBuilder builder = new AccountingEntryBuilder();
        debit(builder, WAGES, "Sueldos", wages);
        debit(builder, EMPLOYER_CONTRIBUTIONS, "Leyes sociales (aporte empleador)", employer);
        credit(builder, WAGES_PAYABLE, "Remuneraciones por pagar", nz(event.netSalary()));
        credit(builder, CONTRIBUTIONS_PAYABLE, "Cotizaciones previsionales por pagar", contributions);
        credit(builder, SINGLE_TAX_PAYABLE, "Impuesto único de segunda categoría", nz(event.singleTax()));

        if (!builder.isBalanced()) {
            throw new IllegalStateException("El asiento de la nómina " + event.period()
                    + " no cuadra: revisa las liquidaciones antes de cerrar el período");
        }

        AccountingEntry entry = new AccountingEntry(
                companyId,
                event.period().atEndOfMonth(),
                "Centralización de remuneraciones " + event.period(),
                referenceId,
                REFERENCE_TYPE,
                null,
                null,
                "REMUNERACIONES",
                referenceId,
                "POSTED",
                builder.build(),
                EntryType.NORMAL);
        accountingEntryService.recordEntry(entry);
        log.info("Nómina {} contabilizada: sueldos {}, líquido {}", event.period(), wages, event.netSalary());
    }

    private void ensurePayrollAccounts(CompanyId companyId) {
        create(companyId, "5201", "Remuneraciones", AccountType.EXPENSE, "Sueldos y salarios");
        create(companyId, WAGES, "Sueldos", AccountType.EXPENSE, "Sueldos del personal");
        create(companyId, EMPLOYER_CONTRIBUTIONS, "Leyes Sociales", AccountType.EXPENSE,
                "Aportes del empleador: SIS, reforma previsional, seguro de cesantía y mutual");
        create(companyId, "2105", "Retenciones", AccountType.LIABILITY, "Retenciones de impuestos");
        create(companyId, SINGLE_TAX_PAYABLE, "Retenciones de Segunda Categoría", AccountType.LIABILITY,
                "Impuesto único de trabajadores dependientes");
        create(companyId, "2107", "Remuneraciones y Cotizaciones por Pagar", AccountType.LIABILITY,
                "Obligaciones con el personal y las instituciones previsionales");
        create(companyId, WAGES_PAYABLE, "Remuneraciones por Pagar", AccountType.LIABILITY,
                "Líquido a pagar a los trabajadores");
        create(companyId, CONTRIBUTIONS_PAYABLE, "Cotizaciones Previsionales por Pagar", AccountType.LIABILITY,
                "AFP, salud y seguro de cesantía a pagar vía Previred");
    }

    private void create(CompanyId companyId, String code, String name, AccountType type, String description) {
        if (accountRepository.findByCode(companyId, code).isEmpty()) {
            accountRepository.save(new Account(companyId, code, name, type, description));
        }
    }

    private static void debit(AccountingEntryBuilder builder, String code, String name, BigDecimal amount) {
        if (amount.signum() > 0) {
            builder.addLine(code, name, amount, BigDecimal.ZERO);
        }
    }

    private static void credit(AccountingEntryBuilder builder, String code, String name, BigDecimal amount) {
        if (amount.signum() > 0) {
            builder.addLine(code, name, BigDecimal.ZERO, amount);
        }
    }

    private static BigDecimal nz(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }
}
