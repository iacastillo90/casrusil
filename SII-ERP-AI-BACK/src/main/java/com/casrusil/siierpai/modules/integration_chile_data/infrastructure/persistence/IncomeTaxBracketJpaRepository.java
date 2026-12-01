package com.casrusil.siierpai.modules.integration_chile_data.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface IncomeTaxBracketJpaRepository extends JpaRepository<IncomeTaxBracketEntity, Long> {

    @Query("select max(b.validFrom) from IncomeTaxBracketEntity b where b.validFrom <= :date")
    Optional<LocalDate> findLatestValidFrom(LocalDate date);

    List<IncomeTaxBracketEntity> findByValidFromOrderByLowerUtmAsc(LocalDate validFrom);
}
