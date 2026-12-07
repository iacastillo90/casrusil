package com.casrusil.siierpai.modules.ai_assistant.application.tools;

import java.util.Set;

/**
 * Roles por herramienta. Replican el {@code @PreAuthorize} del endpoint REST que
 * expone el mismo dato, para que el asistente no amplíe lo que un rol puede ver.
 */
final class ToolRoles {
    /** {@code InvoiceController}. */
    static final Set<String> INVOICES = Set.of("ADMIN", "SALES", "ACCOUNTANT");
    /** {@code AccountingController}. */
    static final Set<String> ACCOUNTING = Set.of("ADMIN", "ACCOUNTANT");
    /** {@code TreasuryController}. */
    static final Set<String> TREASURY = Set.of("ADMIN", "TREASURER", "ACCOUNTANT");
    /** {@code InventoryController}. */
    static final Set<String> INVENTORY = Set.of("ADMIN", "OPERATIONS");
    /** {@code FeeQueryController}. */
    static final Set<String> FEES = Set.of("ADMIN", "ACCOUNTANT");
    /** {@code PayrollController}. */
    static final Set<String> PAYROLL = Set.of("ADMIN", "HR");

    private ToolRoles() {
    }
}
