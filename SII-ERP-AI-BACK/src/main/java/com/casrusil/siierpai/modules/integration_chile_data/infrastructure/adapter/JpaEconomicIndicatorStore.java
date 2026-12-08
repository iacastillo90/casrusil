package com.casrusil.siierpai.modules.integration_chile_data.infrastructure.adapter;

import com.casrusil.siierpai.modules.integration_chile_data.domain.model.EconomicIndicator;
import com.casrusil.siierpai.modules.integration_chile_data.domain.port.out.EconomicIndicatorStore;
import com.casrusil.siierpai.modules.integration_chile_data.infrastructure.persistence.EconomicIndicatorValueEntity;
import com.casrusil.siierpai.modules.integration_chile_data.infrastructure.persistence.EconomicIndicatorValueJpaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Optional;

@Component
public class JpaEconomicIndicatorStore implements EconomicIndicatorStore {

    private final EconomicIndicatorValueJpaRepository repository;

    public JpaEconomicIndicatorStore(EconomicIndicatorValueJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public void saveAll(Collection<EconomicIndicator> indicators) {
        for (EconomicIndicator indicator : indicators) {
            EconomicIndicatorValueEntity entity = new EconomicIndicatorValueEntity();
            entity.setCode(indicator.code());
            entity.setValueDate(indicator.date());
            entity.setValue(indicator.value());
            entity.setSource(indicator.source());
            entity.setFetchedAt(indicator.fetchedAt());
            repository.save(entity);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<EconomicIndicator> findLatest(String code) {
        return repository.findFirstByCodeOrderByValueDateDesc(code)
                .map(e -> new EconomicIndicator(e.getCode(), e.getValue(), e.getValueDate(), e.getSource(),
                        e.getFetchedAt()));
    }
}
