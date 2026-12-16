package com.casrusil.siierpai.modules.sso.domain.model;

/**
 * Estado de la verificación de que quien registró la empresa está facultado para operar su RUT.
 *
 * <p>Una empresa nueva queda {@link #PENDING}: puede usar el ERP, pero no subir certificado,
 * firmar documentos ni consultar al SII hasta que un administrador de la plataforma la apruebe.</p>
 */
public enum CompanyVerificationStatus {
    PENDING,
    VERIFIED,
    REJECTED
}
