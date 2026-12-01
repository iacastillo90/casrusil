package com.casrusil.siierpai.modules.integration_chile_data.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Optional;

public interface LegalParameterJpaRepository extends JpaRepository<LegalParameterEntity, LegalParameterEntity.Key> {

    Optional<LegalParameterEntity> findFirstByCodeAndValidFromLessThanEqualOrderByValidFromDesc(String code, LocalDate date);
}
