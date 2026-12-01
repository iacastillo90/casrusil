package com.casrusil.siierpai.modules.energy.infrastructure.persistence.adapter;

import com.casrusil.siierpai.modules.energy.domain.model.monitoring.Alert;
import com.casrusil.siierpai.modules.energy.domain.model.monitoring.AlertId;
import com.casrusil.siierpai.modules.energy.domain.port.out.AlertRepository;
import com.casrusil.siierpai.modules.energy.infrastructure.persistence.mapper.AlertMapper;
import com.casrusil.siierpai.modules.energy.infrastructure.persistence.repository.AlertJpaRepository;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Component
public class AlertRepositoryAdapter implements AlertRepository {

    private final AlertJpaRepository jpaRepository;
    private final AlertMapper mapper;

    public AlertRepositoryAdapter(AlertJpaRepository jpaRepository, AlertMapper mapper) {
        this.jpaRepository = jpaRepository;
        this.mapper = mapper;
    }

    @Override
    public Alert save(Alert alert) {
        return mapper.toDomain(jpaRepository.save(mapper.toEntity(alert)));
    }

    @Override
    public Optional<Alert> findByIdAndCompanyId(AlertId id, UUID companyId) {
        Objects.requireNonNull(companyId, "companyId requerido");
        return jpaRepository.findByIdAndCompanyId(id.value(), companyId).map(mapper::toDomain);
    }

    @Override
    public List<Alert> findByCompanyId(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId requerido");
        return jpaRepository.findByCompanyIdOrderByCreatedAtDesc(companyId).stream().map(mapper::toDomain).toList();
    }

    @Override
    public List<Alert> findActiveByCompanyId(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId requerido");
        return jpaRepository.findActiveByCompanyId(companyId).stream().map(mapper::toDomain).toList();
    }
}
