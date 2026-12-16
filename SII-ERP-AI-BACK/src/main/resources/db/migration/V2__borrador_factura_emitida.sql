-- Borrador de factura emitido: guarda la factura que salió de él.
ALTER TABLE public.invoice_drafts ADD COLUMN IF NOT EXISTS issued_invoice_id uuid;
