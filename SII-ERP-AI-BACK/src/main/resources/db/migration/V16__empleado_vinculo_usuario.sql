-- V16 (ola 2, B15): alta de empleados por API y vínculo empleado ↔ usuario.
--
-- Un usuario se vincula a lo más a un empleado por empresa: el portal del empleado
-- (/payroll/employee/*) resuelve la ficha por (company_id, user_id) y con dos fichas
-- la consulta fallaría. La API lo valida (409); el índice lo garantiza en la base.
-- Si una base ya tuviera duplicados (solo posible editando por SQL), la migración
-- falla y hay que dejar un solo vínculo por usuario antes de reintentar.
CREATE UNIQUE INDEX IF NOT EXISTS uq_pay_employees_company_user
    ON public.pay_employees (company_id, user_id)
    WHERE user_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_pay_employees_company
    ON public.pay_employees (company_id);
