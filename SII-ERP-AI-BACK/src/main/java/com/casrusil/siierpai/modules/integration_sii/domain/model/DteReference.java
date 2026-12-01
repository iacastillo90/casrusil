package com.casrusil.siierpai.modules.integration_sii.domain.model;

import java.time.LocalDate;

/**
 * Línea del bloque {@code <Referencia>} de un DTE (DTE_v10.xsd, máx. 40).
 *
 * <p>
 * Obligatoria en notas de crédito (61) y débito (56) según el formato DTE v2.5
 * del SII: identifica el documento que se anula o corrige.
 * </p>
 *
 * @param tpoDocRef tipo del documento referenciado (p. ej. "33"); hasta 3 caracteres
 * @param folioRef  folio del documento referenciado
 * @param fchRef    fecha del documento referenciado
 * @param codRef    1 = anula, 2 = corrige texto, 3 = corrige montos (opcional en el XSD)
 * @param razonRef  razón explícita, hasta 90 caracteres
 */
public record DteReference(String tpoDocRef, String folioRef, LocalDate fchRef, Integer codRef, String razonRef) {

    public static final int COD_ANULA = 1;
    public static final int COD_CORRIGE_TEXTO = 2;
    public static final int COD_CORRIGE_MONTOS = 3;
}
