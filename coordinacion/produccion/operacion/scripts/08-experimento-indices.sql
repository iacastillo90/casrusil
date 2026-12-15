-- A5 — EXPERIMENTO en la base local (no es una migración ni un cambio de código):
-- los dos índices de claves foráneas que faltan en las tablas que el backend recorre por
-- factura y por asiento (N+1). Se crean para medir cuánto del tiempo explican.
create index concurrently if not exists a5_exp_invoice_items_invoice on public.invoice_items (invoice_id);
create index concurrently if not exists a5_exp_entry_lines_entry on accounting.accounting_entry_lines (entry_id);
analyze public.invoice_items; analyze accounting.accounting_entry_lines;
