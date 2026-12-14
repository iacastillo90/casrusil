-- D8: el certificado digital es de una PERSONA NATURAL (representante legal o
-- firmante autorizado), no de la sociedad. Se guarda el RUT y el nombre del
-- titular: ese RUT es el RutEnvia de la carátula del EnvioDTE.
ALTER TABLE sso.company_certificates ADD COLUMN IF NOT EXISTS signer_rut varchar(12);
ALTER TABLE sso.company_certificates ADD COLUMN IF NOT EXISTS signer_name varchar(255);

-- V2 sembró filas de ejemplo con certificate_data vacío y la contraseña en claro:
-- no abren ningún .p12 y hacían creer que esas empresas ya tenían certificado.
DELETE FROM sso.company_certificates WHERE certificate_data IS NULL OR length(certificate_data) = 0;

-- A36: un solo certificado por empresa (el servicio reemplaza el anterior al subir uno nuevo).
DELETE FROM sso.company_certificates c
 USING sso.company_certificates d
 WHERE c.company_id = d.company_id AND c.ctid < d.ctid;
CREATE UNIQUE INDEX IF NOT EXISTS uk_company_certificates_company
    ON sso.company_certificates (company_id);
