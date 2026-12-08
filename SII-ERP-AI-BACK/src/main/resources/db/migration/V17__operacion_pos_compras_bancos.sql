-- V17 (ola 2, B3 — operación P4): POS, compras y conciliación bancaria con datos reales.
-- Número asignado tras B4 (#57), que usa V15 y V16. Si entra otra migración antes,
-- esta se renumera al final (misma regla de las olas anteriores).

-- 1. POS: cada venta guarda la boleta emitida (DTE 39) y el asiento que generó.
ALTER TABLE public.pos_transactions ADD COLUMN IF NOT EXISTS boleta_invoice_id uuid;
ALTER TABLE public.pos_transactions ADD COLUMN IF NOT EXISTS boleta_folio bigint;
ALTER TABLE public.pos_transactions ADD COLUMN IF NOT EXISTS accounting_entry_id uuid;

-- 2. Compras: la línea apunta al producto real del inventario (inv_products.id es
-- bigint; la columna product_id uuid nunca pudo enlazarse y queda como legado).
ALTER TABLE public.purchase_order_lines ADD COLUMN IF NOT EXISTS inventory_product_id bigint;
ALTER TABLE public.purchase_orders ADD COLUMN IF NOT EXISTS received_at timestamp(6) without time zone;
ALTER TABLE public.purchase_orders ADD COLUMN IF NOT EXISTS accounting_entry_id uuid;

-- 3. Bancos: origen de cada movimiento y sin duplicados por movimiento del banco.
ALTER TABLE public.bank_sync_transactions ADD COLUMN IF NOT EXISTS source character varying(20);
-- Asiento contable con el que se concilió el movimiento (si se indicó).
ALTER TABLE public.bank_sync_transactions ADD COLUMN IF NOT EXISTS reconciled_entry_id uuid;

-- Los movimientos que inventaba la sincronización anterior ("Pago Proveedores"
-- -150.000 y "Abono Cliente" 500.000 con un id aleatorio) se marcan como simulados:
-- no se borran, pero dejan de mostrarse y de conciliarse.
UPDATE public.bank_sync_transactions
   SET source = 'SIMULATED'
 WHERE source IS NULL
   AND ((description = 'Pago Proveedores' AND amount = -150000)
     OR (description = 'Abono Cliente' AND amount = 500000))
   AND transaction_id ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$';

UPDATE public.bank_sync_transactions SET source = 'SYNC' WHERE source IS NULL;
ALTER TABLE public.bank_sync_transactions ALTER COLUMN source SET NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS ux_bank_sync_tx_company_account_txid
    ON public.bank_sync_transactions (company_id, account_number, transaction_id);
