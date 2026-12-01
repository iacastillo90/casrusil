package com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.out.persistence;

import com.casrusil.siierpai.modules.integration_sii.domain.model.DteEmission;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteExtras;
import com.casrusil.siierpai.modules.integration_sii.domain.port.out.DteEmissionRepository;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.out.persistence.entity.DteEmissionEntity;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.out.persistence.repository.DteEmissionJpaRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Component
public class DteEmissionJpaAdapter implements DteEmissionRepository {

    private static final ObjectMapper JSON = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private final DteEmissionJpaRepository repository;

    public DteEmissionJpaAdapter(DteEmissionJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    public DteEmission insertReservation(DteEmission emission) {
        try {
            return toDomain(repository.saveAndFlush(toEntity(emission)));
        } catch (DataIntegrityViolationException e) {
            throw new DuplicateIdempotencyKeyException(emission.idempotencyKey(), e);
        }
    }

    @Override
    public DteEmission save(DteEmission emission) {
        return toDomain(repository.saveAndFlush(toEntity(emission)));
    }

    @Override
    public Optional<DteEmission> findById(UUID id) {
        return repository.findById(id).map(this::toDomain);
    }

    @Override
    public Optional<DteEmission> findByKey(CompanyId companyId, String idempotencyKey) {
        return repository.findByCompanyIdAndIdempotencyKey(companyId.value(), idempotencyKey).map(this::toDomain);
    }

    @Override
    public Optional<DteEmission> findByInvoiceId(CompanyId companyId, UUID invoiceId) {
        return repository.findFirstByCompanyIdAndInvoiceIdOrderByCreatedAtDesc(companyId.value(), invoiceId)
                .map(this::toDomain);
    }

    private DteEmissionEntity toEntity(DteEmission e) {
        return new DteEmissionEntity(e.id(), e.companyId().value(), e.idempotencyKey(), e.requestHash(),
                e.invoiceId(), e.tipoDte(), e.folio(), e.status().name(), e.dteXml(), e.tedXml(),
                writeExtras(e.extras()), e.createdAt(), Instant.now());
    }

    private DteEmission toDomain(DteEmissionEntity e) {
        return new DteEmission(e.getId(), new CompanyId(e.getCompanyId()), e.getIdempotencyKey(),
                e.getRequestHash(), e.getInvoiceId(), e.getTipoDte(), e.getFolio(),
                DteEmission.Status.valueOf(e.getStatus()), e.getDteXml(), e.getTedXml(),
                readExtras(e.getExtrasJson()), e.getCreatedAt());
    }

    private static String writeExtras(DteExtras extras) {
        try {
            return JSON.writeValueAsString(extras != null ? extras : DteExtras.empty());
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("No se pudieron serializar los datos del DTE", ex);
        }
    }

    private static DteExtras readExtras(String json) {
        if (json == null || json.isBlank()) {
            return DteExtras.empty();
        }
        try {
            return JSON.readValue(json, DteExtras.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Datos del DTE guardados con formato inválido", ex);
        }
    }
}
