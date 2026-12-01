-- PROVISIONAL (A2, feat/p1-dte): se renumera a la siguiente versión libre al
-- hacer rebase justo antes del push autorizado.
--
-- Emisiones de DTE: clave de idempotencia por empresa (doble clic o reintento
-- nunca consumen dos folios) y XML con timbre tal como se emitió (para envío
-- al SII y PDF sin regenerar el TED).

CREATE TABLE IF NOT EXISTS integration_sii.dte_emissions (
    id               uuid         NOT NULL,
    company_id       uuid         NOT NULL,
    idempotency_key  varchar(100) NOT NULL,
    request_hash     varchar(64)  NOT NULL,
    invoice_id       uuid,
    tipo_dte         integer      NOT NULL,
    folio            bigint,
    status           varchar(16)  NOT NULL,
    dte_xml          text,
    ted_xml          text,
    extras_json      text,
    created_at       timestamp with time zone NOT NULL,
    updated_at       timestamp with time zone NOT NULL,
    CONSTRAINT dte_emissions_pkey PRIMARY KEY (id),
    CONSTRAINT uk_dte_emissions_company_key UNIQUE (company_id, idempotency_key),
    CONSTRAINT ck_dte_emissions_status CHECK (status IN ('EMITIENDO', 'EMITIDO'))
);

CREATE INDEX IF NOT EXISTS idx_dte_emissions_company_invoice
    ON integration_sii.dte_emissions (company_id, invoice_id);
