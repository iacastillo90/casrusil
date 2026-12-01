-- C7 / P6 (AUDITORIA-FRONT-3): charging_sessions, energy_measurements y energy_alerts
-- guardan datos de empresa (cargas, consumo, ingresos, alertas de estaciones) pero no
-- tenían columna de empresa. Los servicios filtraban, cuando filtraban, a través de la
-- estación; varios reportes sumaban las sesiones de todas las empresas.
--
-- Se agrega company_id a las tres tablas y toda consulta de la aplicación filtra por él.
--
-- Backfill (la estación es la dueña: charging_stations.company_id es NOT NULL):
--   charging_sessions   <- charging_stations por station_id
--   energy_measurements <- charging_sessions por session_id
--   energy_alerts       <- charging_sessions por session_id; si no tiene sesión,
--                          charging_stations por station_id
--
-- Las columnas quedan nullable a propósito, igual que fleet.vehicles en V5: una fila
-- huérfana (estación o sesión que ya no existe, o alerta de sistema sin estación) no
-- tiene empresa deducible, queda con company_id NULL y ninguna empresa la ve. No se
-- borra para no destruir datos en bases ya desplegadas. Toda fila nueva se guarda
-- con la empresa de su estación.

ALTER TABLE public.charging_sessions   ADD COLUMN IF NOT EXISTS company_id uuid;
ALTER TABLE public.energy_measurements ADD COLUMN IF NOT EXISTS company_id uuid;
ALTER TABLE public.energy_alerts       ADD COLUMN IF NOT EXISTS company_id uuid;

UPDATE public.charging_sessions s
   SET company_id = st.company_id
  FROM public.charging_stations st
 WHERE s.company_id IS NULL
   AND st.id = s.station_id;

UPDATE public.energy_measurements m
   SET company_id = s.company_id
  FROM public.charging_sessions s
 WHERE m.company_id IS NULL
   AND s.id = m.session_id;

UPDATE public.energy_alerts a
   SET company_id = s.company_id
  FROM public.charging_sessions s
 WHERE a.company_id IS NULL
   AND a.session_id IS NOT NULL
   AND s.id = a.session_id;

UPDATE public.energy_alerts a
   SET company_id = st.company_id
  FROM public.charging_stations st
 WHERE a.company_id IS NULL
   AND a.station_id IS NOT NULL
   AND st.id = a.station_id;

CREATE INDEX IF NOT EXISTS idx_charging_sessions_company_started
    ON public.charging_sessions USING btree (company_id, started_at);
CREATE INDEX IF NOT EXISTS idx_energy_measurements_company
    ON public.energy_measurements USING btree (company_id);
CREATE INDEX IF NOT EXISTS idx_energy_alerts_company_created
    ON public.energy_alerts USING btree (company_id, created_at);

COMMENT ON COLUMN public.charging_sessions.company_id IS
    'Empresa dueña de la estación donde ocurrió la sesión. NULL solo en filas huérfanas previas a V6, que ninguna empresa ve.';
COMMENT ON COLUMN public.energy_measurements.company_id IS
    'Empresa de la sesión medida. NULL solo en filas huérfanas previas a V6, que ninguna empresa ve.';
COMMENT ON COLUMN public.energy_alerts.company_id IS
    'Empresa de la sesión o estación de la alerta. NULL en alertas sin estación ni sesión, que ninguna empresa ve.';
