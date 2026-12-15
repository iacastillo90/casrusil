-- B35 (auditoría v7): boletas del POS guardadas con vencimiento emisión + plazo.
--
-- InvoiceDueDatePolicy.assign no distinguía las boletas (39 y 41): las emitidas por el
-- POS después de V19 quedaron con due_date = date + 30 y due_date_source
-- PLAZO_LEGAL_30_DIAS (o PLAZO_CONFIGURADO_N_DIAS). Una boleta se paga en el acto:
-- vence el día de emisión y su fuente es CONTADO, como ya dejó V19 a las anteriores.
--
-- Solo se tocan las que tienen la fuente calculada por plazo; un vencimiento que vino
-- en el documento (DOCUMENTO) se respeta. No cambia montos ni el estado de pago.

UPDATE invoicing.invoices
SET due_date = date,
    due_date_source = 'CONTADO'
WHERE type_code IN (39, 41)
  AND date IS NOT NULL
  AND (due_date_source = 'PLAZO_LEGAL_30_DIAS' OR due_date_source LIKE 'PLAZO_CONFIGURADO_%');
