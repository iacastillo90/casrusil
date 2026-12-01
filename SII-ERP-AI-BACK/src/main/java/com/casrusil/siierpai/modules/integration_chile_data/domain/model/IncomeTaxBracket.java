package com.casrusil.siierpai.modules.integration_chile_data.domain.model;

import java.math.BigDecimal;

/**
 * Tramo mensual del Impuesto Único de Segunda Categoría, expresado en UTM.
 *
 * @param lowerUtm  límite inferior (excluido) en UTM
 * @param upperUtm  límite superior (incluido) en UTM; {@code null} = sin tope
 * @param factor    factor del tramo
 * @param rebateUtm cantidad a rebajar, en UTM
 */
public record IncomeTaxBracket(BigDecimal lowerUtm, BigDecimal upperUtm, BigDecimal factor, BigDecimal rebateUtm) {
}
