-- El plan de cuentas se crea al registrar la empresa (en segundo plano) y también al importar o al
-- arrancar. Si dos procesos lo crean a la vez quedaban cuentas duplicadas y las búsquedas por código
-- fallaban. Se eliminan los duplicados (los asientos guardan el código, no el id) y se impide que
-- vuelvan a aparecer.
DELETE FROM accounting.accounts a
USING (
    SELECT id, row_number() OVER (PARTITION BY company_id, code ORDER BY id) AS rn
    FROM accounting.accounts
) d
WHERE a.id = d.id AND d.rn > 1;

CREATE UNIQUE INDEX IF NOT EXISTS uq_accounts_company_code ON accounting.accounts (company_id, code);
