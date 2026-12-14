-- V5-02 (D4): las alertas de acuse de recibo leen solo las compras de la empresa
-- emitidas en los últimos 8 días. Este índice evita recorrer todas las facturas
-- de la empresa para encontrarlas.
create index if not exists idx_invoices_company_tx_date
    on invoicing.invoices (company_id, transaction_type, date);
