-- C7 / P6 (AUDITORIA-FRONT-3): las últimas tablas de negocio sin columna de empresa.
-- Mismo patrón que V5 (flota) y V6 (energía).
--
-- NOMBRE PROVISIONAL: se renumera con la siguiente versión libre justo antes del push.
--
--   public.maintenance_records              <- charging_stations por station_id
--   sustainability.sustainability_records   <- invoicing.invoices por invoice_id
--   public.fs_green_suppliers               sin backfill: la tabla no tiene ninguna
--                                           referencia a una empresa ni la siembra ninguna
--                                           migración; una fila previa queda con NULL.
--
-- Las columnas quedan nullable a propósito, igual que V5/V6: una fila huérfana no tiene
-- empresa deducible, queda con company_id NULL y ninguna empresa la ve. No se borra para
-- no destruir datos en bases ya desplegadas. Toda fila nueva se guarda con su empresa.

ALTER TABLE public.maintenance_records              ADD COLUMN IF NOT EXISTS company_id uuid;
ALTER TABLE public.fs_green_suppliers               ADD COLUMN IF NOT EXISTS company_id uuid;
ALTER TABLE sustainability.sustainability_records   ADD COLUMN IF NOT EXISTS company_id uuid;

UPDATE public.maintenance_records m
   SET company_id = st.company_id
  FROM public.charging_stations st
 WHERE m.company_id IS NULL
   AND st.id = m.station_id;

UPDATE sustainability.sustainability_records s
   SET company_id = i.company_id
  FROM invoicing.invoices i
 WHERE s.company_id IS NULL
   AND i.id = s.invoice_id;

CREATE INDEX IF NOT EXISTS idx_maintenance_records_company_scheduled
    ON public.maintenance_records USING btree (company_id, scheduled_date);
CREATE INDEX IF NOT EXISTS idx_fs_green_suppliers_company_category
    ON public.fs_green_suppliers USING btree (company_id, category);
CREATE INDEX IF NOT EXISTS idx_sustainability_records_company_calculated
    ON sustainability.sustainability_records USING btree (company_id, calculated_at);

COMMENT ON COLUMN public.maintenance_records.company_id IS
    'Empresa dueña de la estación mantenida. NULL solo en filas huérfanas previas a esta migración, que ninguna empresa ve.';
COMMENT ON COLUMN public.fs_green_suppliers.company_id IS
    'Empresa que registró el proveedor verde. NULL solo en filas previas a esta migración, que ninguna empresa ve.';
COMMENT ON COLUMN sustainability.sustainability_records.company_id IS
    'Empresa de la factura que originó el cálculo. NULL solo en filas huérfanas previas a esta migración, que ninguna empresa ve.';
