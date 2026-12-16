package com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.out.persistence;

import com.casrusil.siierpai.modules.integration_sii.domain.model.Caf;
import com.casrusil.siierpai.modules.integration_sii.domain.port.out.CafRepository;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.out.persistence.entity.CafEntity;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.out.persistence.repository.CafJpaRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

@Component
public class CafJpaAdapter implements CafRepository {

    private final CafJpaRepository jpaRepo;
    // CafParser is needed to deserialize the raw XML back into a Caf domain object
    private final com.casrusil.siierpai.modules.integration_sii.infrastructure.parser.CafParser cafParser;

    public CafJpaAdapter(CafJpaRepository jpaRepo,
                         com.casrusil.siierpai.modules.integration_sii.infrastructure.parser.CafParser cafParser) {
        this.jpaRepo = jpaRepo;
        this.cafParser = cafParser;
    }

    @Override
    public void save(CompanyId companyId, Caf caf) {
        CafEntity e = new CafEntity();
        e.setId(UUID.randomUUID());
        e.setCompanyId(companyId.value().toString());
        e.setXmlContent(caf.xmlContent());
        e.setInitialFolio(caf.rangoDesde());
        e.setFinalFolio(caf.rangoHasta());
        e.setCurrentFolio(caf.rangoDesde());
        jpaRepo.save(e);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public Optional<Long> allocateNextFolio(CompanyId companyId, String tipoDte, long minimumFolio) {
        for (CafEntity e : jpaRepo.lockByCompanyId(companyId.value().toString())) {
            String tipo;
            try {
                tipo = cafParser.parse(e.getXmlContent()).tipoDte();
            } catch (Exception ex) {
                continue; // CAF ilegible: no se usa para timbrar
            }
            if (!tipoDte.equals(tipo)) {
                continue;
            }
            long current = e.getCurrentFolio() != null ? e.getCurrentFolio() : e.getInitialFolio();
            long folio = Math.max(current, Math.max(minimumFolio, e.getInitialFolio()));
            if (folio <= e.getFinalFolio()) {
                e.setCurrentFolio(folio + 1);
                jpaRepo.save(e);
                return Optional.of(folio);
            }
        }
        return Optional.empty();
    }

    @Override
    public java.util.Map<String, Long> remainingFoliosByType(CompanyId companyId) {
        java.util.Map<String, Long> remaining = new java.util.TreeMap<>();
        for (CafEntity e : jpaRepo.findByCompanyId(companyId.value().toString())) {
            String tipo;
            try {
                tipo = cafParser.parse(e.getXmlContent()).tipoDte();
            } catch (Exception ex) {
                continue;
            }
            long current = e.getCurrentFolio() != null ? e.getCurrentFolio() : e.getInitialFolio();
            long left = Math.max(0, e.getFinalFolio() - current + 1);
            remaining.merge(tipo, left, Long::sum);
        }
        return remaining;
    }

    @Override
    public Optional<Caf> findActiveForFolio(CompanyId companyId, String tipoDte, Long folio) {
        // Solo los CAF de la empresa, del tipo de documento pedido y que cubran el folio.
        return jpaRepo.findByCompanyId(companyId.value().toString()).stream()
            .filter(e -> folio >= e.getInitialFolio() && folio <= e.getFinalFolio())
            .map(e -> {
                try {
                    return cafParser.parse(e.getXmlContent());
                } catch (Exception ex) {
                    throw new RuntimeException("Error deserializing CAF from DB", ex);
                }
            })
            .filter(caf -> tipoDte == null || tipoDte.equals(caf.tipoDte()))
            .findFirst();
    }
}
