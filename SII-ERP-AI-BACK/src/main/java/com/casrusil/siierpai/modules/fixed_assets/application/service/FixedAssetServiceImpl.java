package com.casrusil.siierpai.modules.fixed_assets.application.service;

import com.casrusil.siierpai.modules.accounting.domain.model.Account;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountConstants;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountType;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryBuilder;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryService;
import com.casrusil.siierpai.modules.fixed_assets.domain.model.FixedAsset;
import com.casrusil.siierpai.modules.fixed_assets.infrastructure.persistence.entity.FixedAssetEntity;
import com.casrusil.siierpai.modules.fixed_assets.infrastructure.persistence.repository.FixedAssetJpaRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Registro de activos fijos y depreciación mensual con su asiento contable.
 *
 * <p>
 * Cada ejecución deprecia un mes (y los meses que hayan quedado atrás) y registra un solo asiento
 * del período: debe Depreciación del ejercicio, haber Depreciación acumulada. El asiento lleva como
 * referencia el período, así que ejecutar dos veces el mismo mes no deprecia dos veces. Un período
 * contable cerrado rechaza el asiento y no cambia ningún activo.
 */
@Service
@Transactional
public class FixedAssetServiceImpl {

    public static final String REFERENCE_TYPE = "FIXED_ASSET_DEPRECIATION";
    private static final ZoneId CHILE = ZoneId.of("America/Santiago");

    private final FixedAssetJpaRepository faRepo;
    private final AccountingEntryService accountingEntryService;
    private final AccountingEntryRepository accountingEntryRepository;
    private final AccountRepository accountRepository;

    public FixedAssetServiceImpl(FixedAssetJpaRepository faRepo, AccountingEntryService accountingEntryService,
            AccountingEntryRepository accountingEntryRepository, AccountRepository accountRepository) {
        this.faRepo = faRepo;
        this.accountingEntryService = accountingEntryService;
        this.accountingEntryRepository = accountingEntryRepository;
        this.accountRepository = accountRepository;
    }

    /** Registra con la vida útil de la tabla del SII y depreciación normal. */
    public FixedAsset registerAsset(CompanyId companyId, String name, String category, BigDecimal purchaseValue,
            LocalDate purchaseDate) {
        return registerAsset(companyId, name, category, purchaseValue, purchaseDate, null, null);
    }

    public FixedAsset registerAsset(CompanyId companyId, String name, String category, BigDecimal purchaseValue,
            LocalDate purchaseDate, Integer usefulLifeMonths, String depreciationMethod) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Indica el nombre del activo.");
        }
        if (category == null || category.isBlank()) {
            throw new IllegalArgumentException("Indica el tipo de activo (por ejemplo VEHICLE, IT o MACHINERY).");
        }
        if (purchaseValue == null || purchaseValue.compareTo(BigDecimal.valueOf(2)) < 0) {
            throw new IllegalArgumentException("El valor de compra debe ser mayor a $1.");
        }
        if (purchaseDate == null || purchaseDate.isAfter(LocalDate.now(CHILE))) {
            throw new IllegalArgumentException("Indica la fecha de compra; no puede ser futura.");
        }
        String normalizedCategory = category.trim().toUpperCase(Locale.ROOT);
        String method = depreciationMethod == null || depreciationMethod.isBlank()
                ? FixedAsset.METHOD_NORMAL
                : depreciationMethod.trim().toUpperCase(Locale.ROOT);
        if (!FixedAsset.METHOD_NORMAL.equals(method) && !FixedAsset.METHOD_ACCELERATED.equals(method)
                && !FixedAsset.METHOD_INSTANT.equals(method)) {
            throw new IllegalArgumentException("El método de depreciación debe ser NORMAL, ACELERADA o INSTANTANEA.");
        }
        int life = usefulLifeMonths != null ? usefulLifeMonths : FixedAsset.defaultUsefulLife(normalizedCategory);
        if (life < 12 || life > 1200) {
            throw new IllegalArgumentException("La vida útil debe estar entre 12 y 1200 meses.");
        }

        FixedAssetEntity e = new FixedAssetEntity();
        e.setId(UUID.randomUUID());
        e.setCompanyId(companyId.value().toString());
        e.setName(name.trim());
        e.setCategory(normalizedCategory);
        e.setPurchaseValue(purchaseValue);
        e.setPurchaseDate(purchaseDate);
        e.setCurrentResidualValue(purchaseValue);
        e.setUsefulLifeMonths(life);
        e.setDepreciationMethod(method);
        faRepo.save(e);
        return toDomain(e);
    }

    @Transactional(readOnly = true)
    public List<FixedAsset> getAssets(CompanyId companyId) {
        return faRepo.findByCompanyId(companyId.value().toString()).stream().map(this::toDomain).toList();
    }

    /** Deprecia el mes en curso (hora de Chile). */
    public DepreciationRunResult runMonthlyDepreciation(CompanyId companyId) {
        return runMonthlyDepreciation(companyId, YearMonth.now(CHILE));
    }

    public DepreciationRunResult runMonthlyDepreciation(CompanyId companyId, YearMonth period) {
        if (period.isAfter(YearMonth.now(CHILE))) {
            throw new IllegalArgumentException("No se puede depreciar un mes futuro (" + period + ").");
        }
        String referenceId = period.toString();
        if (accountingEntryRepository.existsByReference(companyId, REFERENCE_TYPE, referenceId)) {
            throw new IllegalStateException("La depreciación de " + period + " ya está registrada.");
        }

        List<FixedAssetEntity> entities = faRepo.findByCompanyId(companyId.value().toString());
        List<FixedAssetEntity> changed = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        int depreciated = 0;
        for (FixedAssetEntity entity : entities) {
            FixedAsset asset = toDomain(entity);
            BigDecimal amount = asset.depreciateThrough(period);
            if (asset.lastDepreciationYearMonth() != null
                    && !asset.getLastDepreciationPeriod().equals(entity.getLastDepreciationPeriod())) {
                entity.setLastDepreciationPeriod(asset.getLastDepreciationPeriod());
                entity.setCurrentResidualValue(asset.getCurrentResidualValue());
                changed.add(entity);
            }
            if (amount.signum() > 0) {
                total = total.add(amount);
                depreciated++;
            }
        }

        boolean entryCreated = false;
        if (total.signum() > 0) {
            ensureAccounts(companyId);
            AccountingEntryBuilder builder = new AccountingEntryBuilder();
            builder.addLine(AccountConstants.DEPRECIACION_DEL_EJERCICIO, "Depreciación del ejercicio", total,
                    BigDecimal.ZERO);
            builder.addLine(AccountConstants.DEPRECIACION_ACUMULADA, "Depreciación acumulada", BigDecimal.ZERO,
                    total);
            AccountingEntry entry = new AccountingEntry(companyId, period.atEndOfMonth(),
                    "Depreciación de activo fijo " + period, referenceId, REFERENCE_TYPE, null, null,
                    "DEPRECIACION", referenceId, "POSTED", builder.build(), EntryType.NORMAL);
            // Lanza si el período está cerrado; la transacción se revierte y ningún activo cambia.
            accountingEntryService.recordEntry(entry);
            entryCreated = true;
        }
        faRepo.saveAll(changed);
        return new DepreciationRunResult(referenceId, depreciated, total, entryCreated);
    }

    private void ensureAccounts(CompanyId companyId) {
        create(companyId, AccountConstants.DEPRECIACION_DEL_EJERCICIO, "Depreciación del Ejercicio",
                AccountType.EXPENSE, "Gasto por depreciación de activo fijo");
        create(companyId, AccountConstants.DEPRECIACION_ACUMULADA, "Depreciación Acumulada", AccountType.ASSET,
                "Cuenta complementaria de activo fijo (saldo acreedor)");
    }

    private void create(CompanyId companyId, String code, String name, AccountType type, String description) {
        if (accountRepository.findByCode(companyId, code).isEmpty()) {
            accountRepository.save(new Account(companyId, code, name, type, description));
        }
    }

    private FixedAsset toDomain(FixedAssetEntity e) {
        int life = e.getUsefulLifeMonths() != null ? e.getUsefulLifeMonths()
                : FixedAsset.defaultUsefulLife(e.getCategory());
        return new FixedAsset(e.getId(), CompanyId.fromString(e.getCompanyId()), e.getName(), e.getCategory(),
                e.getPurchaseValue(), e.getPurchaseDate(), life, e.getDepreciationMethod(),
                e.getCurrentResidualValue(),
                e.getLastDepreciationPeriod() != null ? YearMonth.parse(e.getLastDepreciationPeriod()) : null);
    }

    /**
     * @param period       mes depreciado (YYYY-MM)
     * @param assets       activos que se depreciaron en esta ejecución
     * @param totalAmount  monto del asiento
     * @param entryCreated si se registró asiento (no lo hay si ningún activo tenía saldo por depreciar)
     */
    public record DepreciationRunResult(String period, int assets, BigDecimal totalAmount, boolean entryCreated) {
    }
}
