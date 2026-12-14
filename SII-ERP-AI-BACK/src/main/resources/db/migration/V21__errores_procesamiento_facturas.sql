-- D3 (B06): errores de procesos automáticos de facturación, visibles para el usuario.
--
-- Antes, un folio del RCV que no se podía registrar solo quedaba en el log del
-- servidor. Ahora queda aquí, por empresa, hasta que se resuelve (a mano o porque una
-- sincronización posterior registró el mismo documento). Se lista en
-- GET /api/v1/invoices/processing-errors y en GET /api/v1/audit/alerts.
CREATE TABLE IF NOT EXISTS invoicing.processing_errors (
    id          uuid                     NOT NULL PRIMARY KEY,
    company_id  uuid                     NOT NULL,
    source      character varying(40)    NOT NULL,
    reference   character varying(200)   NOT NULL,
    error_code  character varying(60)    NOT NULL,
    message     character varying(1000)  NOT NULL,
    occurred_at timestamp(6) with time zone NOT NULL,
    resolved_at timestamp(6) with time zone
);

CREATE INDEX IF NOT EXISTS idx_processing_errors_open
    ON invoicing.processing_errors (company_id, occurred_at DESC)
    WHERE resolved_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_processing_errors_reference
    ON invoicing.processing_errors (company_id, source, reference)
    WHERE resolved_at IS NULL;
