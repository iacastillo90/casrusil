
package com.casrusil.siierpai.modules.accounting.infrastructure.persistence;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.infrastructure.persistence.entity.AccountingEntryEntity;
import com.casrusil.siierpai.modules.accounting.infrastructure.persistence.entity.AccountingEntryLineEmbeddable;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Component;

import java.time.ZoneId;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Adaptador de persistencia para asientos contables.
 * 
 * <p>
 * Implementa la interfaz del dominio {@link AccountingEntryRepository} usando
 * JPA.
 * Realiza el mapeo entre entidades de dominio y entidades JPA.
 * 
 * @see AccountingEntryRepository
 * @see AccountingEntryJpaRepository
 * @since 1.0
 */
@Component
public class AccountingEntryJpaAdapter implements AccountingEntryRepository {

        private final AccountingEntryJpaRepository jpaRepository;
        private final com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository accountRepository;

        public AccountingEntryJpaAdapter(AccountingEntryJpaRepository jpaRepository,
                        com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository accountRepository) {
                this.jpaRepository = jpaRepository;
                this.accountRepository = accountRepository;
        }

        @Override
        public void save(AccountingEntry entry) {
                AccountingEntryEntity entity = toEntity(entry);
                jpaRepository.save(entity);
        }

        /** Todas las fechas contables se interpretan en hora de Chile, al guardar y al consultar. */
        private static final ZoneId CHILE_ZONE = ZoneId.of("America/Santiago");

        @Override
        public boolean existsByReference(CompanyId companyId, String referenceType, String referenceId) {
                return jpaRepository.existsByCompanyIdAndReferenceTypeAndReferenceId(companyId.value(), referenceType,
                                referenceId);
        }

        @Override
        public List<AccountingEntry> findByReference(CompanyId companyId, String referenceType, String referenceId) {
                return toDomain(companyId, jpaRepository.findByCompanyIdAndReferenceTypeAndReferenceId(
                                companyId.value(), referenceType, referenceId));
        }

        @Override
        public List<AccountingEntry> findByCompanyId(CompanyId companyId) {
                return toDomain(companyId, jpaRepository.findByCompanyId(companyId.value()));
        }

        @Override
        public List<AccountingEntry> findByCompanyIdAndEntryDateBetween(
                        CompanyId companyId,
                        java.time.LocalDate from,
                        java.time.LocalDate to) {
                java.time.Instant startDate = from.atStartOfDay(CHILE_ZONE).toInstant();
                java.time.Instant endDate = to.atTime(java.time.LocalTime.MAX).atZone(CHILE_ZONE).toInstant();

                return toDomain(companyId, jpaRepository.findByCompanyIdAndOccurredOnBetween(
                                companyId.value(),
                                startDate,
                                endDate));
        }

        @Override
        public List<com.casrusil.siierpai.modules.accounting.domain.model.AccountMovement> findMovementsByAccount(
                        CompanyId companyId, String accountCode, java.time.LocalDate from, java.time.LocalDate to) {
                java.time.Instant startDate = from.atStartOfDay(CHILE_ZONE).toInstant();
                java.time.Instant endDate = to.atTime(java.time.LocalTime.MAX).atZone(CHILE_ZONE).toInstant();

                return jpaRepository.findMovementsByAccount(companyId.value(), accountCode, startDate, endDate);
        }

        private AccountingEntryEntity toEntity(AccountingEntry entry) {
                List<AccountingEntryLineEmbeddable> lineEntities = entry.getLines().stream()
                                .map(line -> new AccountingEntryLineEmbeddable(
                                                line.accountCode(),
                                                line.debit(),
                                                line.credit()))
                                .collect(Collectors.toList());

                // Convert LocalDate (Domain) to Instant (Entity)
                // We use start of day at Chile zone to ensure correct date persistence
                java.time.Instant occurredOn = entry.getEntryDate().atStartOfDay(CHILE_ZONE).toInstant();

                return new AccountingEntryEntity(
                                entry.getId(),
                                entry.getCompanyId().value(),
                                occurredOn,
                                entry.getDescription(),
                                entry.getReferenceId(),
                                entry.getReferenceType(),
                                entry.getTaxPayerId(),
                                entry.getTaxPayerName(),
                                entry.getDocumentType(),
                                entry.getDocumentNumber(),
                                entry.getStatus(),
                                lineEntities,
                                entry.getType());
        }

        /**
         * Convierte una lista de entidades cargando los nombres de cuenta una sola vez por empresa
         * (antes se hacía una consulta por cada línea de cada asiento).
         */
        private List<AccountingEntry> toDomain(CompanyId companyId, List<AccountingEntryEntity> entities) {
                if (entities.isEmpty()) {
                        return List.of();
                }
                java.util.Map<String, String> namesByCode = accountRepository.findAll(companyId).stream()
                                .collect(Collectors.toMap(
                                                com.casrusil.siierpai.modules.accounting.domain.model.Account::getCode,
                                                com.casrusil.siierpai.modules.accounting.domain.model.Account::getName,
                                                (a, b) -> a));
                return entities.stream().map(e -> toDomain(e, namesByCode)).collect(Collectors.toList());
        }

        private AccountingEntry toDomain(AccountingEntryEntity entity, java.util.Map<String, String> namesByCode) {
                List<AccountingEntryLine> lines = entity.getLines().stream()
                                .map(line -> new AccountingEntryLine(
                                                line.getAccountCode(),
                                                namesByCode.getOrDefault(line.getAccountCode(), "Unknown"),
                                                line.getDebit(),
                                                line.getCredit()))
                                .collect(Collectors.toList());

                java.time.LocalDate entryDate = java.time.LocalDate.ofInstant(entity.getOccurredOn(), CHILE_ZONE);

                return new AccountingEntry(
                                entity.getId(),
                                new CompanyId(entity.getCompanyId()),
                                entryDate,
                                entity.getDescription(),
                                entity.getReferenceId(),
                                entity.getReferenceType(),
                                entity.getTaxPayerId(),
                                entity.getTaxPayerName(),
                                entity.getDocumentType(),
                                entity.getDocumentNumber(),
                                entity.getStatus(),
                                lines,
                                entity.getType());
        }

        @Override
        public List<AccountingEntry> findInPeriodForClasses(CompanyId companyId, java.time.LocalDate from,
                        java.time.LocalDate to, List<Integer> classes) {
                // For simplicity and speed in this demo, fetching all by company and filtering
                // in memory.
                // In production with millions of rows, use a custom @Query join or Criteria
                // API.
                return findByCompanyId(companyId).stream()
                                .filter(entry -> !entry.getEntryDate().isBefore(from)
                                                && !entry.getEntryDate().isAfter(to))
                                .filter(entry -> entry.getLines().stream()
                                                .anyMatch(line -> classes.stream()
                                                                .anyMatch(cls -> line.accountCode()
                                                                                .startsWith(String.valueOf(cls)))))
                                .collect(Collectors.toList());
        }

        @Override
        public void deleteByReferenceTypeAndPeriod(CompanyId companyId, String referenceType, java.time.LocalDate from,
                        java.time.LocalDate to) {
                java.time.Instant startDate = from.atStartOfDay(CHILE_ZONE).toInstant();
                java.time.Instant endDate = to.atTime(java.time.LocalTime.MAX).atZone(CHILE_ZONE).toInstant();

                jpaRepository.deleteByCompanyIdAndReferenceTypeAndOccurredOnBetween(
                                companyId.value(),
                                referenceType,
                                startDate,
                                endDate);
        }
}
