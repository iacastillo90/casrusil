-- =====================================================================================
-- Migración de datos: códigos de cuenta con puntos -> plan de cuentas de 6 dígitos
-- Rama integracionv1 (diciembre 2026). NO se ejecuta sola: correrla a mano, una vez,
-- después de respaldar la base, y revisar el resultado de los SELECT de control.
--
-- Por qué: los asientos automáticos (facturas, cargas eléctricas) usaban códigos como
-- "1.1.05.001" mientras el plan sembrado y el F29 usan "110501". El F29, el balance y el
-- cierre no veían esos asientos. Desde esta rama todo el código usa los de 6 dígitos.
--
-- Qué hace:
--   1. Cambia el código en las líneas de asiento.
--   2. En el plan de cuentas, borra la cuenta con puntos si la empresa ya tiene la de
--      6 dígitos; si no la tiene, la renombra.
--   3. Corrige el tipo de documento de las boletas guardadas con 58 (el SII usa 39).
--
-- Qué NO hace (requiere revisión del contador, por eso queda fuera):
--   - Reclasificar movimientos de tesorería que se registraron contra 310101 (Capital)
--     u otras cuentas equivocadas antes de corregir CashManagementService.
--   - Reclasificar depreciaciones registradas contra 520101 (Sueldos).
-- =====================================================================================

BEGIN;

CREATE TEMP TABLE account_code_map (old_code varchar PRIMARY KEY, new_code varchar NOT NULL) ON COMMIT DROP;
INSERT INTO account_code_map (old_code, new_code) VALUES
    ('1.1.01.001', '110101'),  -- Caja
    ('1.1.02.001', '110201'),  -- Banco
    ('1.1.03.001', '110301'),  -- Existencias
    ('1.1.03.999', '110399'),  -- Existencias por clasificar
    ('1.1.05.001', '110501'),  -- Clientes nacionales
    ('1.1.05.002', '110502'),  -- Clientes carga eléctrica
    ('1.1.08.001', '110801'),  -- IVA crédito fiscal
    ('1.5.01.001', '120101'),  -- Activo fijo
    ('2.1.01.001', '210101'),  -- Proveedores nacionales
    ('2.1.01.005', '210102'),  -- Proveedores de energía
    ('2.1.02.001', '210102'),  -- Proveedores de energía (código antiguo del módulo de carga)
    ('2.1.04.001', '210401'),  -- IVA débito fiscal
    ('4.1.01.001', '410101'),  -- Ventas nacionales
    ('4.1.02.001', '410103'),  -- Ingresos por carga eléctrica
    ('5.1.02.001', '510201'),  -- Costo de energía
    ('5.1.03.025', '520901'),  -- Gastos generales
    ('5.9.99.999', '599999');  -- Gastos por clasificar

-- Control previo: cuántas líneas se van a cambiar por código.
SELECT l.account_code AS codigo_antiguo, m.new_code AS codigo_nuevo, count(*) AS lineas
FROM accounting.accounting_entry_lines l
JOIN account_code_map m ON m.old_code = l.account_code
GROUP BY l.account_code, m.new_code
ORDER BY 1;

-- 1. Líneas de asiento.
UPDATE accounting.accounting_entry_lines l
SET account_code = m.new_code
FROM account_code_map m
WHERE l.account_code = m.old_code;

-- 2a. Cuentas con puntos que ya tienen su par de 6 dígitos en la misma empresa: sobran.
DELETE FROM accounting.accounts a
USING account_code_map m
WHERE a.code = m.old_code
  AND EXISTS (SELECT 1 FROM accounting.accounts b WHERE b.company_id = a.company_id AND b.code = m.new_code);

-- 2b. Las que quedan se renombran (si una empresa tenía dos códigos antiguos que van al mismo
--     código nuevo, se conserva una sola).
DELETE FROM accounting.accounts a
USING account_code_map m, account_code_map m2, accounting.accounts a2
WHERE a.code = m.old_code AND a2.code = m2.old_code
  AND a2.company_id = a.company_id AND m2.new_code = m.new_code
  AND a2.code < a.code;

UPDATE accounting.accounts a
SET code = m.new_code
FROM account_code_map m
WHERE a.code = m.old_code;

-- 3. Boletas guardadas con el código 58.
UPDATE invoicing.invoices SET type_code = 39 WHERE type_code = 58;

-- Control posterior: no deben quedar códigos con puntos.
SELECT 'lineas' AS tabla, count(*) FROM accounting.accounting_entry_lines WHERE account_code LIKE '%.%'
UNION ALL
SELECT 'cuentas', count(*) FROM accounting.accounts WHERE code LIKE '%.%';

-- Revisar los resultados y, si todo está bien, COMMIT. Si algo no cuadra, ROLLBACK.
COMMIT;
