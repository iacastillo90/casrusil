-- PROVISIONAL (A2, feat/p1-dte): se renumera a la siguiente versión libre al
-- hacer rebase justo antes del push autorizado.
--
-- Pedido de A3: el folio es único por emisor, no por empresa. Dos proveedores
-- distintos pueden emitirle a la empresa una factura 33 con el mismo folio, y
-- el índice anterior (company_id, type_code, folio) impedía registrar la
-- segunda compra. La aplicación ya comprobaba la unicidad con el emisor
-- (existsByCompanyIdAndTypeCodeAndFolioAndIssuerRut).

DROP INDEX IF EXISTS invoicing.uk_invoices_company_type_folio;
ALTER TABLE invoicing.invoices DROP CONSTRAINT IF EXISTS uk_invoices_company_type_folio;

CREATE UNIQUE INDEX IF NOT EXISTS uk_invoices_company_type_folio_issuer
    ON invoicing.invoices (company_id, type_code, folio, issuer_rut);
