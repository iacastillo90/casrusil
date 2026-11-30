package com.casrusil.siierpai.modules.fleet.infrastructure.persistence.repository;

import com.casrusil.siierpai.modules.fleet.infrastructure.persistence.entity.VehicleEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface VehicleJpaRepository extends JpaRepository<VehicleEntity, UUID> {
    List<VehicleEntity> findByCompanyId(UUID companyId);

    Optional<VehicleEntity> findByIdAndCompanyId(UUID id, UUID companyId);

    Optional<VehicleEntity> findByLicensePlateAndCompanyId(String licensePlate, UUID companyId);

    Optional<VehicleEntity> findByRfidTagAndCompanyIdIsNotNull(String rfidTag);

    long deleteByIdAndCompanyId(UUID id, UUID companyId);
}
