package com.casrusil.siierpai.modules.compliance.infrastructure.persistence.repository;

import com.casrusil.siierpai.modules.compliance.infrastructure.persistence.entity.CompanyTaxSettingsEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface CompanyTaxSettingsJpaRepository extends JpaRepository<CompanyTaxSettingsEntity, UUID> {
}
