-- D12: factura desde cotización.
--
-- Al aceptar una cotización (CrmServiceImpl publica QuoteAcceptedEvent) se crea un
-- BORRADOR de factura: no tiene folio, no va al SII y no genera asiento. La emisión
-- pasa por "Revisar y emitir" (POST /api/v1/invoices con draftId), que asigna el folio
-- desde el CAF y marca el borrador como emitido en la misma transacción.

-- Una línea de cotización puede ser exenta de IVA. Las existentes quedan afectas.
ALTER TABLE public.crm_quote_lines ADD COLUMN IF NOT EXISTS exempt boolean NOT NULL DEFAULT false;

CREATE TABLE IF NOT EXISTS invoicing.invoice_drafts (
    id             uuid                        NOT NULL PRIMARY KEY,
    company_id     uuid                        NOT NULL,
    quote_id       uuid                        NOT NULL,
    tipo_dte       integer                     NOT NULL,
    receiver_rut   character varying(20)       NOT NULL,
    receiver_name  character varying(255),
    net_amount     numeric(19,2)               NOT NULL,
    exempt_amount  numeric(19,2)               NOT NULL,
    tax_amount     numeric(19,2)               NOT NULL,
    total_amount   numeric(19,2)               NOT NULL,
    status         character varying(20)       NOT NULL,
    invoice_id     uuid,
    created_at     timestamp(6) with time zone NOT NULL,
    emitted_at     timestamp(6) with time zone,
    CONSTRAINT ck_invoice_drafts_status CHECK (status IN ('PENDIENTE', 'EMITIDO', 'DESCARTADO')),
    CONSTRAINT ck_invoice_drafts_tipo CHECK (tipo_dte IN (33, 34))
);

-- Una cotización genera a lo más un borrador (aceptar dos veces no duplica la factura).
CREATE UNIQUE INDEX IF NOT EXISTS uk_invoice_drafts_company_quote
    ON invoicing.invoice_drafts (company_id, quote_id);

CREATE INDEX IF NOT EXISTS idx_invoice_drafts_company_status
    ON invoicing.invoice_drafts (company_id, status, created_at DESC);

CREATE TABLE IF NOT EXISTS invoicing.invoice_draft_lines (
    id           uuid                     NOT NULL PRIMARY KEY,
    draft_id     uuid                     NOT NULL REFERENCES invoicing.invoice_drafts (id) ON DELETE CASCADE,
    line_number  integer                  NOT NULL,
    description  character varying(255)   NOT NULL,
    quantity     numeric(19,4)            NOT NULL,
    unit_price   numeric(19,4)            NOT NULL,
    amount       numeric(19,2)            NOT NULL,
    exempt       boolean                  NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_invoice_draft_lines_draft
    ON invoicing.invoice_draft_lines (draft_id, line_number);
