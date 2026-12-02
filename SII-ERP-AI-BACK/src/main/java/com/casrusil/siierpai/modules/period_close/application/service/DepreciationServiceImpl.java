package com.casrusil.siierpai.modules.period_close.application.service;

/**
 * Eliminado en la ronda P2: devolvía un texto fijo ("5 activos, $45,000") como si
 * hubiera depreciado. La depreciación real se ejecuta desde
 * {@code accounting.application.service.DepreciationService}
 * (POST de depreciación mensual en /accounting/assets).
 */
final class DepreciationServiceImpl {
    private DepreciationServiceImpl() {
    }
}
