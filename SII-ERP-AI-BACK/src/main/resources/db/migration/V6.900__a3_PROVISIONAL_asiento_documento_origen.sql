-- A3 (P2) — PROVISIONAL: renombrar a la siguiente versión libre (V7, V8…) justo
-- antes del push autorizado. No editar una vez integrada.
--
-- Idempotencia de los asientos automáticos: cada documento tributario genera a lo
-- sumo UN asiento. Antes se deduplicaba solo por folio (reference_id), que choca
-- entre una compra y una venta con el mismo folio de emisores distintos.

ALTER TABLE accounting.accounting_entries
    ADD COLUMN IF NOT EXISTS source_document_id uuid;

-- Rellena el documento de origen de los asientos de factura ya existentes cuando
-- la coincidencia (empresa + tipo DTE + folio + libro) es única. Si hay más de una
-- factura candidata se deja en NULL: no se adivina.
WITH candidates AS (
    SELECT e.id AS entry_id, MIN(i.id::text)::uuid AS invoice_id, COUNT(*) AS n
    FROM accounting.accounting_entries e
    JOIN invoicing.invoices i
      ON i.company_id = e.company_id
     AND e.reference_type IN ('INVOICE', 'FACTURA_AI')
     AND e.reference_id = i.folio::text
     AND e.document_type = i.type_code::text
     AND ((e.type = 'SALE' AND i.transaction_type = 'SALE')
       OR (e.type = 'PURCHASE' AND i.transaction_type = 'PURCHASE'))
    WHERE e.source_document_id IS NULL
    GROUP BY e.id
),
unique_candidates AS (
    SELECT c.entry_id, c.invoice_id
    FROM candidates c
    WHERE c.n = 1
      -- dos asientos del mismo documento (duplicado previo): no se marca ninguno
      AND (SELECT COUNT(*) FROM candidates c2 WHERE c2.invoice_id = c.invoice_id AND c2.n = 1) = 1
)
UPDATE accounting.accounting_entries e
SET source_document_id = u.invoice_id
FROM unique_candidates u
WHERE e.id = u.entry_id;

CREATE UNIQUE INDEX IF NOT EXISTS uk_accounting_entries_company_source_document
    ON accounting.accounting_entries (company_id, source_document_id)
    WHERE source_document_id IS NOT NULL;
