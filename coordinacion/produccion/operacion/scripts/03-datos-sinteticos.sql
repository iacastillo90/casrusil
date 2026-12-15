-- A5 — datos SINTÉTICOS de carga sobre las empresas registradas por 02-registrar-empresas.mjs.
-- Uso: psql -v ON_ERROR_STOP=1 -v grande=20000 -v total=100000 -f 03-datos-sinteticos.sql
-- Reparte :total facturas: la empresa A5 1 ("grande") recibe :grande; el resto se reparte
-- en partes iguales entre las otras 49. Cada factura lleva 2 líneas (public.invoice_items) y
-- un asiento de 3 líneas (accounting), como deja DocumentAccountingService. Un 30 % de las
-- facturas tiene además un asiento de pago (reference_type = 'PAYMENT').
-- Fechas en 2025-01-01 .. 2026-12-14. 60 % ventas, 40 % compras. Tipos 33/34/61/39.
-- Determinista: setseed(0.42). Nada real: RUT 76.xxx.xxx sin DV válido de personas.
\set ON_ERROR_STOP 1
begin;
select setseed(0.42);

create temp table a5_emp as
select c.id, c.rut, row_number() over (order by c.rut) as n
from sso.companies c where c.razon_social like 'Empresa Sintética A5 %';

create temp table a5_plan as
select e.id as company_id, e.rut,
       case when e.n = 1 then :grande
            else ceil((:total - :grande)::numeric / ((select count(*) from a5_emp) - 1))::int end as cuantas
from a5_emp e;

create temp table a5_fact as
select gen_random_uuid() as id, p.company_id, p.rut as emp_rut, g as k,
       case when random() < 0.6 then 'SALE' else 'PURCHASE' end as tx,
       (array[33,33,33,33,33,33,34,61,39])[1 + floor(random()*9)::int] as tipo,
       date '2025-01-01' + floor(random() * (date '2026-12-14' - date '2025-01-01'))::int as fecha,
       (10000 + floor(random() * 4990000))::numeric as neto,
       floor(random()*900)::int as contraparte
from a5_plan p, generate_series(1, p.cuantas) g;

insert into invoicing.invoices (id, business_name, receiver_name, company_id, date, due_date, folio,
  issuer_rut, receiver_rut, net_amount, tax_amount, total_amount, transaction_type, type_code,
  payment_status, origin, dte_status, version, sii_status_attempts, due_date_source)
select f.id,
  case when f.tx = 'SALE' then 'Empresa A5' else 'Proveedor Sintético ' || f.contraparte end,
  case when f.tx = 'SALE' then 'Cliente Sintético ' || f.contraparte else 'Empresa A5' end,
  f.company_id, f.fecha, f.fecha + 30, f.k,
  case when f.tx = 'SALE' then f.emp_rut else '76' || lpad(f.contraparte::text, 6, '0') || '-1' end,
  case when f.tx = 'SALE' then '76' || lpad(f.contraparte::text, 6, '0') || '-1' else f.emp_rut end,
  f.neto, case when f.tipo = 34 then 0 else round(f.neto * 0.19) end,
  f.neto + case when f.tipo = 34 then 0 else round(f.neto * 0.19) end,
  f.tx, f.tipo,
  (array['PENDING','PENDING','PAID','PAID','PAID','OVERDUE'])[1 + floor(random()*6)::int],
  'RCV', case when f.tx = 'SALE' and random() < 0.002 then 'ENVIADO' else 'ACEPTADO' end, 0, 0, 'EMISION_MAS_30'
from a5_fact f;

insert into public.invoice_items (id, amount, item_code, item_name, line_number, price, quantity, unit_measure, invoice_id)
select gen_random_uuid(), round(f.neto / 2), 'SKU-' || l, 'Ítem sintético ' || l, l, round(f.neto / 2), 1, 'UN', f.id
from a5_fact f, generate_series(1, 2) l;

create temp table a5_asiento as
select gen_random_uuid() as eid, f.* from a5_fact f;

insert into accounting.accounting_entries (id, company_id, description, document_number, document_type,
  occurred_on, reference_id, reference_type, status, tax_payer_id, tax_payer_name, type, version, source_document_id)
select a.eid, a.company_id, 'Asiento sintético ' || a.tipo || '-' || a.k, a.k::text, a.tipo::text,
  a.fecha::timestamptz, a.id::text, 'INVOICE', 'POSTED', null, null, a.tx, 0, a.id
from a5_asiento a;

insert into accounting.accounting_entry_lines (entry_id, account_code, debit, credit)
select a.eid, x.code, x.debit, x.credit
from a5_asiento a,
lateral (values
  (case when a.tx='SALE' then '110501' else '5298' end, case when a.tx='SALE' then a.neto + round(a.neto*0.19) else a.neto end, 0::numeric),
  (case when a.tx='SALE' then '410101' else '110801' end, case when a.tx='SALE' then 0 else round(a.neto*0.19) end, case when a.tx='SALE' then a.neto else 0 end),
  (case when a.tx='SALE' then '210401' else '210101' end, 0::numeric, case when a.tx='SALE' then round(a.neto*0.19) else a.neto + round(a.neto*0.19) end)
) x(code, debit, credit);

-- Pagos: 30 % de las facturas.
create temp table a5_pago as
select gen_random_uuid() as pid, f.* from a5_fact f where random() < 0.30;

insert into accounting.accounting_entries (id, company_id, description, document_number, document_type,
  occurred_on, reference_id, reference_type, status, type, version)
select p.pid, p.company_id, 'Pago sintético ' || p.k, p.k::text, p.tipo::text,
  (p.fecha + 10)::timestamptz, p.id::text, 'PAYMENT', 'POSTED', 'NORMAL', 0
from a5_pago p;

insert into accounting.accounting_entry_lines (entry_id, account_code, debit, credit)
select p.pid, x.code, x.debit, x.credit
from a5_pago p,
lateral (values
  (case when p.tx='SALE' then '110201' else '210101' end, round(p.neto*0.5), 0::numeric),
  (case when p.tx='SALE' then '110501' else '110201' end, 0::numeric, round(p.neto*0.5))
) x(code, debit, credit);

commit;
analyze;
select (select count(*) from a5_emp) as empresas,
       (select count(*) from invoicing.invoices) as facturas,
       (select count(*) from public.invoice_items) as lineas_factura,
       (select count(*) from accounting.accounting_entries) as asientos,
       (select count(*) from accounting.accounting_entry_lines) as lineas_asiento;
