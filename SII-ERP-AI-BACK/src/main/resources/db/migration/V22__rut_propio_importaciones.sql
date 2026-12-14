-- D3 (F08): facturas importadas desde el CSV del SII antes de 4ca2d1d guardaban el
-- RUT de la propia empresa como el literal 'EMPRESA_PROPIA' (emisor en ventas,
-- receptor en compras). El código ya toma el RUT de la empresa de la sesión; aquí se
-- corrigen los datos que hubieran quedado con el literal. Si no hay ninguno, no hace nada.

-- Receptor de compras: no forma parte de la clave única, se reemplaza siempre.
UPDATE invoicing.invoices i
SET receiver_rut = c.rut
FROM sso.companies c
WHERE c.id = i.company_id
  AND i.receiver_rut = 'EMPRESA_PROPIA'
  AND c.rut IS NOT NULL AND btrim(c.rut) <> '';

-- Emisor de ventas: es parte de uk_invoices_company_type_folio_issuer. Si el mismo
-- folio ya se volvió a importar con el RUT real, la fila con el literal se deja tal
-- cual para no violar la clave (queda visible como duplicado para revisión manual).
UPDATE invoicing.invoices i
SET issuer_rut = c.rut
FROM sso.companies c
WHERE c.id = i.company_id
  AND i.issuer_rut = 'EMPRESA_PROPIA'
  AND c.rut IS NOT NULL AND btrim(c.rut) <> ''
  AND NOT EXISTS (
      SELECT 1 FROM invoicing.invoices d
      WHERE d.company_id = i.company_id
        AND d.type_code = i.type_code
        AND d.folio = i.folio
        AND d.issuer_rut = c.rut);
