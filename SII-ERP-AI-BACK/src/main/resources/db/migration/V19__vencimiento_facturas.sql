-- B33 (auditoría v6): vencimiento real de las facturas.
--
-- Hasta ahora Invoice copiaba la fecha de emisión en due_date cuando el documento
-- no traía vencimiento. Desde esta versión el backend lo asigna al guardar con
-- InvoiceDueDatePolicy (emisión + app.cuentas.plazo-pago-dias, 30 por omisión) y
-- guarda de dónde sale en due_date_source:
--   DOCUMENTO            vencimiento informado por el documento (FchVenc del DTE)
--   PLAZO_LEGAL_30_DIAS  emisión + 30 días corridos (Ley 19.983 / Ley 21.131)
--   PLAZO_CONFIGURADO_N_DIAS  emisión + el plazo configurado, si no es 30
--   CONTADO              boleta pagada en el acto (POS)
--
-- Datos existentes:
--   1. Boletas (39 y 41) con vencimiento nulo o igual a la emisión: se cobran en el
--      acto; conservan la fecha y quedan como CONTADO.
--   2. Resto con vencimiento nulo, igual o anterior a la emisión: emisión + 30 días
--      (el plazo legal; una migración no puede leer la configuración de la app).
--   3. Vencimiento posterior a la emisión: venía del documento, se conserva.

ALTER TABLE invoicing.invoices
    ADD COLUMN IF NOT EXISTS due_date_source character varying(40);

UPDATE invoicing.invoices
SET due_date = date,
    due_date_source = 'CONTADO'
WHERE due_date_source IS NULL
  AND type_code IN (39, 41)
  AND (due_date IS NULL OR due_date = date);

UPDATE invoicing.invoices
SET due_date = date + 30,
    due_date_source = 'PLAZO_LEGAL_30_DIAS'
WHERE due_date_source IS NULL
  AND (due_date IS NULL OR due_date <= date);

UPDATE invoicing.invoices
SET due_date_source = 'DOCUMENTO'
WHERE due_date_source IS NULL
  AND due_date > date;
