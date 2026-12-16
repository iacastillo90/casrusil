-- Activos fijos: vida útil y método por activo, y el último mes depreciado para no depreciar dos
-- veces el mismo período. Los activos existentes conservan la vida útil que tenían fija en el
-- código (vehículos 84 meses, el resto 120).
ALTER TABLE public.fixed_assets ADD COLUMN IF NOT EXISTS useful_life_months integer;
ALTER TABLE public.fixed_assets ADD COLUMN IF NOT EXISTS depreciation_method character varying(20);
ALTER TABLE public.fixed_assets ADD COLUMN IF NOT EXISTS last_depreciation_period character varying(7);

UPDATE public.fixed_assets
   SET useful_life_months = CASE WHEN category = 'VEHICLE' THEN 84 ELSE 120 END
 WHERE useful_life_months IS NULL;
UPDATE public.fixed_assets SET depreciation_method = 'NORMAL' WHERE depreciation_method IS NULL;
