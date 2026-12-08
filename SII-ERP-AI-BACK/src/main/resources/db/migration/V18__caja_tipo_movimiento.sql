-- Tipo de movimiento de caja (decisión del contador, auditoría v5).
--
-- 1. treasury_cash_transactions.movement_type: TRASPASO_BANCO, INGRESO o EGRESO.
--    Los movimientos ya registrados quedan en NULL: no se reinterpretan ni se
--    tocan sus asientos (los ingresos antiguos siguen en 4201).
-- 2. Cuenta transitoria 4299 "Ingresos por Clasificar" para todas las empresas
--    que aún no la tengan (las nuevas la reciben del seeder del plan).

ALTER TABLE public.treasury_cash_transactions
    ADD COLUMN IF NOT EXISTS movement_type character varying(20);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'ck_treasury_cash_movement_type'
    ) THEN
        ALTER TABLE public.treasury_cash_transactions
            ADD CONSTRAINT ck_treasury_cash_movement_type
            CHECK (movement_type IS NULL OR movement_type IN ('TRASPASO_BANCO', 'INGRESO', 'EGRESO'));
    END IF;
END $$;

INSERT INTO accounting.accounts (id, company_id, code, name, type, description, active)
SELECT gen_random_uuid(), c.id, '4299', 'Ingresos por Clasificar', 'REVENUE',
       'Ingresos de caja pendientes de clasificación (cuenta transitoria)', true
FROM sso.companies c
WHERE NOT EXISTS (
    SELECT 1 FROM accounting.accounts a WHERE a.company_id = c.id AND a.code = '4299'
);
