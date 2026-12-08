package com.casrusil.siierpai.modules.integration_chile_data.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface EconomicIndicatorValueJpaRepository
        extends JpaRepository<EconomicIndicatorValueEntity, EconomicIndicatorValueEntity.Key> {

    Optional<EconomicIndicatorValueEntity> findFirstByCodeOrderByValueDateDesc(String code);
}
