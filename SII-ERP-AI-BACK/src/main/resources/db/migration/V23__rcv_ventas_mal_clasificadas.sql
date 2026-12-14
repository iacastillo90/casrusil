-- D9: ventas del RCV registradas como compras.
--
-- Hasta D9, DtesDownloadedEvent no traía el libro del RCV y DtesDownloadedListener
-- registraba TODO como compra (origin = 'SII_SYNC', transaction_type = 'PURCHASE'), con
-- su asiento de compra (IVA crédito en vez de débito). Esta migración corrige lo que se
-- puede reconocer sin adivinar:
--
--   VENTA      la "compra" la emitió la propia empresa (emisor = RUT de la empresa):
--              nadie se compra a sí mismo. Se reclasifica como venta y su asiento se
--              rehace como asiento de venta (Clientes / IVA débito / Ventas).
--   DUPLICADO  la "compra" es el espejo de una venta que ya está registrada (misma
--              empresa, tipo, folio, fecha y total, y su emisor es el cliente de esa
--              venta). Se borra junto con su asiento: la venta ya tiene el suyo.
--
-- No se toca un documento con pagos registrados (asientos PAYMENT): queda para revisión
-- manual. Si el período del documento ya está cerrado, se deja una alerta F29 para
-- rectificar (igual que DocumentAccountingService con un documento tardío).
-- Sin filas afectadas, no hace nada.

CREATE TEMP TABLE d9_rcv_mal_clasificadas ON COMMIT DROP AS
SELECT i.id,
       i.company_id,
       i.date,
       i.folio,
       i.tax_amount,
       CASE WHEN EXISTS (
                SELECT 1
                FROM invoicing.invoices s
                WHERE s.company_id = i.company_id
                  AND s.id <> i.id
                  AND s.transaction_type = 'SALE'
                  AND s.type_code = i.type_code
                  AND s.folio = i.folio
                  AND s.date = i.date
                  AND s.total_amount = i.total_amount
                  AND upper(replace(replace(s.receiver_rut, '.', ''), ' ', ''))
                      = upper(replace(replace(i.issuer_rut, '.', ''), ' ', '')))
            THEN 'DUPLICADO'
            ELSE 'VENTA'
       END AS accion
FROM invoicing.invoices i
JOIN sso.companies c ON c.id = i.company_id
WHERE i.origin = 'SII_SYNC'
  AND i.transaction_type = 'PURCHASE'
  AND (
        upper(replace(replace(i.issuer_rut, '.', ''), ' ', ''))
            = upper(replace(replace(c.rut, '.', ''), ' ', ''))
     OR EXISTS (
            SELECT 1
            FROM invoicing.invoices s
            WHERE s.company_id = i.company_id
              AND s.id <> i.id
              AND s.transaction_type = 'SALE'
              AND s.type_code = i.type_code
              AND s.folio = i.folio
              AND s.date = i.date
              AND s.total_amount = i.total_amount
              AND upper(replace(replace(s.receiver_rut, '.', ''), ' ', ''))
                  = upper(replace(replace(i.issuer_rut, '.', ''), ' ', '')))
  )
  AND NOT EXISTS (
        SELECT 1
        FROM accounting.accounting_entries p
        WHERE p.company_id = i.company_id
          AND p.reference_type = 'PAYMENT'
          AND p.reference_id = i.id::text);

-- Alerta F29 si el período ya estaba cerrado (el IVA declarado cambia).
INSERT INTO accounting.f29_alerts (id, company_id, period_year, period_month, invoice_folio, vat_difference,
                                   reason, created_at, resolved)
SELECT gen_random_uuid(), m.company_id, extract(year FROM m.date)::int, extract(month FROM m.date)::int,
       m.folio, m.tax_amount, 'RCV_VENTA_RECLASIFICADA', now(), false
FROM d9_rcv_mal_clasificadas m
WHERE EXISTS (SELECT 1 FROM accounting.closed_periods cp
              WHERE cp.company_id = m.company_id AND cp.period = to_char(m.date, 'YYYY-MM'))
  AND NOT EXISTS (SELECT 1 FROM accounting.f29_alerts a
                  WHERE a.company_id = m.company_id
                    AND a.period_year = extract(year FROM m.date)::int
                    AND a.period_month = extract(month FROM m.date)::int
                    AND a.invoice_folio = m.folio);

-- ---------------------------------------------------------------- DUPLICADO
DELETE FROM accounting.accounting_entry_lines l
USING accounting.accounting_entries e, d9_rcv_mal_clasificadas m
WHERE l.entry_id = e.id
  AND e.company_id = m.company_id
  AND e.source_document_id = m.id
  AND m.accion = 'DUPLICADO';

DELETE FROM accounting.accounting_entries e
USING d9_rcv_mal_clasificadas m
WHERE e.company_id = m.company_id
  AND e.source_document_id = m.id
  AND m.accion = 'DUPLICADO';

DELETE FROM public.invoice_items it
USING d9_rcv_mal_clasificadas m
WHERE it.invoice_id = m.id AND m.accion = 'DUPLICADO';

DELETE FROM sustainability.sustainability_records sr
USING d9_rcv_mal_clasificadas m
WHERE sr.invoice_id = m.id AND m.accion = 'DUPLICADO';

DELETE FROM invoicing.invoices i
USING d9_rcv_mal_clasificadas m
WHERE i.id = m.id AND m.accion = 'DUPLICADO';

-- ---------------------------------------------------------------- VENTA
-- El documento pasa a venta. El emisor ya es la empresa; el receptor queda como estaba
-- (el RCV no trajo el cliente: se completa a mano si hace falta).
UPDATE invoicing.invoices i
SET transaction_type = 'SALE',
    receiver_name = COALESCE(i.receiver_name, i.business_name)
FROM d9_rcv_mal_clasificadas m
WHERE i.id = m.id AND m.accion = 'VENTA';

-- Cuentas de venta, por si la empresa no las tuviera (mismo plan que el seeder).
INSERT INTO accounting.accounts (id, active, code, company_id, description, name, type)
SELECT gen_random_uuid(), true, a.code, x.company_id, a.name, a.name, a.type
FROM (SELECT DISTINCT company_id FROM d9_rcv_mal_clasificadas WHERE accion = 'VENTA') x
CROSS JOIN (VALUES ('110501', 'Clientes Nacionales', 'ASSET'),
                   ('210401', 'IVA Débito Fiscal del Mes', 'LIABILITY'),
                   ('410101', 'Ventas Nacionales', 'REVENUE'),
                   ('410102', 'Ventas Exentas', 'REVENUE')) AS a(code, name, type)
WHERE NOT EXISTS (SELECT 1 FROM accounting.accounts ac WHERE ac.company_id = x.company_id AND ac.code = a.code);

-- Montos del asiento de venta, con las mismas reglas que DocumentAccountingService:
-- documentos exentos sin IVA ni neto afecto; lo que no es neto ni IVA es exento; las
-- notas de crédito (61, 112) invierten debe y haber.
CREATE TEMP TABLE d9_asientos_venta ON COMMIT DROP AS
SELECT e.id AS entry_id,
       i.id AS invoice_id,
       i.type_code IN (61, 112) AS nota_credito,
       i.total_amount AS total,
       CASE WHEN i.type_code IN (34, 41, 110, 111, 112) THEN 0 ELSE COALESCE(i.tax_amount, 0) END AS iva,
       CASE WHEN i.type_code IN (34, 41, 110, 111, 112) THEN 0 ELSE COALESCE(i.net_amount, 0) END AS neto
FROM accounting.accounting_entries e
JOIN d9_rcv_mal_clasificadas m ON m.id = e.source_document_id AND m.company_id = e.company_id
JOIN invoicing.invoices i ON i.id = m.id
WHERE m.accion = 'VENTA'
  AND e.type = 'PURCHASE';

DELETE FROM accounting.accounting_entry_lines l
USING d9_asientos_venta a
WHERE l.entry_id = a.entry_id
  AND a.total - a.neto - a.iva >= 0;

INSERT INTO accounting.accounting_entry_lines (entry_id, account_code, debit, credit)
SELECT a.entry_id, l.code,
       CASE WHEN l.debe <> a.nota_credito THEN l.monto ELSE 0 END,
       CASE WHEN l.debe <> a.nota_credito THEN 0 ELSE l.monto END
FROM d9_asientos_venta a
CROSS JOIN LATERAL (VALUES ('110501', true,  a.total),
                           ('210401', false, a.iva),
                           ('410101', false, a.neto),
                           ('410102', false, a.total - a.neto - a.iva)) AS l(code, debe, monto)
WHERE a.total - a.neto - a.iva >= 0
  AND l.monto <> 0;

UPDATE accounting.accounting_entries e
SET type = 'SALE',
    description = regexp_replace(e.description, '^Compra', 'Venta'),
    tax_payer_id = i.receiver_rut
FROM d9_asientos_venta a
JOIN invoicing.invoices i ON i.id = a.invoice_id
WHERE e.id = a.entry_id
  AND a.total - a.neto - a.iva >= 0;
