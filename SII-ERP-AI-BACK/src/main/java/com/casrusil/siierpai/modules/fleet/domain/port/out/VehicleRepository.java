package com.casrusil.siierpai.modules.fleet.domain.port.out;

import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;

import com.casrusil.siierpai.modules.fleet.domain.model.Vehicle;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Puerto de salida para persistencia de vehículos.
 */
public interface VehicleRepository {

    /** Vehículos de la empresa (C4). No existe un findAll sin empresa. */
    List<Vehicle> findByCompany(CompanyId companyId);

    /** Guarda el vehículo; debe traer su empresa. */
    Vehicle save(Vehicle vehicle);

    Optional<Vehicle> findById(CompanyId companyId, UUID id);

    Optional<Vehicle> findByLicensePlate(CompanyId companyId, String licensePlate);

    /**
     * Búsqueda por RFID para autorizar una carga OCPP. El cargador no tiene sesión
     * ni empresa; el tag es único en toda la base y solo se usa para decidir si se
     * acepta la carga, sin devolver datos del vehículo a ningún usuario. Los
     * vehículos sin empresa (ejemplos de V2) no se devuelven.
     */
    Optional<Vehicle> findOwnedByRfidTagForChargerAuthorization(String rfidTag);

    void delete(CompanyId companyId, UUID id);
}
