package com.casrusil.siierpai.modules.fleet.infrastructure.persistence.adapter;

import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.transaction.annotation.Transactional;
import com.casrusil.siierpai.modules.fleet.domain.model.Vehicle;
import com.casrusil.siierpai.modules.fleet.domain.model.VehicleStatus;
import com.casrusil.siierpai.modules.fleet.domain.port.out.VehicleRepository;
import com.casrusil.siierpai.modules.fleet.infrastructure.persistence.entity.VehicleEntity;
import com.casrusil.siierpai.modules.fleet.infrastructure.persistence.repository.VehicleJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class VehicleRepositoryAdapter implements VehicleRepository {

    private final VehicleJpaRepository jpaRepository;

    @Override
    public List<Vehicle> findByCompany(CompanyId companyId) {
        return jpaRepository.findByCompanyId(companyId.getValue()).stream()
                .map(this::mapToDomain)
                .toList();
    }

    @Override
    public Vehicle save(Vehicle vehicle) {
        if (vehicle.getCompanyId() == null) {
            throw new IllegalArgumentException("Un vehículo siempre se guarda con su empresa (C4)");
        }
        VehicleEntity entity = mapToEntity(vehicle);
        VehicleEntity saved = jpaRepository.save(entity);
        return mapToDomain(saved);
    }

    @Override
    public Optional<Vehicle> findById(CompanyId companyId, UUID id) {
        return jpaRepository.findByIdAndCompanyId(id, companyId.getValue()).map(this::mapToDomain);
    }

    @Override
    public Optional<Vehicle> findOwnedByRfidTagForChargerAuthorization(String rfidTag) {
        return jpaRepository.findByRfidTagAndCompanyIdIsNotNull(rfidTag).map(this::mapToDomain);
    }

    @Override
    public Optional<Vehicle> findByLicensePlate(CompanyId companyId, String licensePlate) {
        return jpaRepository.findByLicensePlateAndCompanyId(licensePlate, companyId.getValue())
                .map(this::mapToDomain);
    }

    @Override
    @Transactional
    public void delete(CompanyId companyId, UUID id) {
        jpaRepository.deleteByIdAndCompanyId(id, companyId.getValue());
    }

    private VehicleEntity mapToEntity(Vehicle domain) {
        return VehicleEntity.builder()
                .id(domain.getId())
                .companyId(domain.getCompanyId().getValue())
                .licensePlate(domain.getLicensePlate())
                .brand(domain.getBrand())
                .model(domain.getModel())
                .year(domain.getYear())
                .rfidTag(domain.getRfidTag())
                .status(domain.getStatus() != null ? domain.getStatus().name() : null)
                .batteryLevel(domain.getBatteryLevel())
                .currentChargingStationId(domain.getCurrentChargingStationId())
                .lastChargingSession(domain.getLastChargingSession())
                .createdAt(domain.getCreatedAt())
                .build();
    }

    private Vehicle mapToDomain(VehicleEntity entity) {
        return Vehicle.builder()
                .id(entity.getId())
                .companyId(entity.getCompanyId() != null ? CompanyId.of(entity.getCompanyId()) : null)
                .licensePlate(entity.getLicensePlate())
                .brand(entity.getBrand())
                .model(entity.getModel())
                .year(entity.getYear())
                .rfidTag(entity.getRfidTag())
                .status(entity.getStatus() != null ? VehicleStatus.valueOf(entity.getStatus()) : null)
                .batteryLevel(entity.getBatteryLevel())
                .currentChargingStationId(entity.getCurrentChargingStationId())
                .lastChargingSession(entity.getLastChargingSession())
                .createdAt(entity.getCreatedAt())
                .build();
    }
}
