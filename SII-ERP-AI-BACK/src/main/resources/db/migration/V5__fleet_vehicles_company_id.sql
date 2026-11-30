-- C4 (AUDITORIA-FRONT-3): la flota era global. fleet.vehicles no tenía empresa y
-- todas las empresas veían los mismos vehículos.
--
-- Se agrega company_id y todas las consultas de la aplicación filtran por él.
-- La columna queda nullable a propósito: los 3 vehículos de ejemplo sembrados por
-- V2 (ABCD12, EFGH34, IJKL56) no pertenecen a ninguna empresa, quedan con
-- company_id NULL y ninguna empresa los ve. No se borran para no destruir datos en
-- bases ya desplegadas; un vehículo nuevo siempre se guarda con su empresa.
ALTER TABLE fleet.vehicles ADD COLUMN IF NOT EXISTS company_id uuid;

CREATE INDEX IF NOT EXISTS idx_fleet_vehicles_company ON fleet.vehicles USING btree (company_id);

COMMENT ON COLUMN fleet.vehicles.company_id IS
    'Empresa dueña del vehículo. NULL solo en los vehículos de ejemplo de V2, que ninguna empresa ve.';
