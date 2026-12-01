package com.casrusil.siierpai.modules.integration_chile_data.domain.model;

/**
 * Códigos de los parámetros legales guardados en {@code legal_parameters}.
 *
 * <p>Cada valor tiene una fecha de vigencia ({@code valid_from}); se usa el último
 * valor vigente a la fecha consultada. Las tasas se guardan como fracción
 * (11,44 % = 0.1144). La fuente oficial de cada valor queda en la columna
 * {@code source} de la tabla.</p>
 *
 * <p>Las tasas AFP por administradora usan el código {@code AFP_WORKER_RATE.<AFP>},
 * por ejemplo {@code AFP_WORKER_RATE.HABITAT}; ver {@link #afpWorkerRate(String)}.</p>
 */
public final class LegalParameterCode {

    private LegalParameterCode() {
    }

    // --- Previsión (AFP, SIS, Seguro Social de la Ley 21.735) ---
    public static final String AFP_WORKER_RATE_PREFIX = "AFP_WORKER_RATE.";
    /** Aporte del empleador a la cuenta individual (Ley 21.735). */
    public static final String AFP_EMPLOYER_INDIVIDUAL_RATE = "AFP_EMPLOYER_INDIVIDUAL_RATE";
    /** Seguro de Invalidez y Sobrevivencia, cargo empleador. */
    public static final String SIS_EMPLOYER_RATE = "SIS_EMPLOYER_RATE";
    /** Seguro Social (Ley 21.735), total a pagar por el empleador. */
    public static final String SOCIAL_SECURITY_EMPLOYER_RATE = "SOCIAL_SECURITY_EMPLOYER_RATE";
    /** Parte del Seguro Social destinada a compensación por expectativa de vida. */
    public static final String LIFE_EXPECTANCY_EMPLOYER_RATE = "LIFE_EXPECTANCY_EMPLOYER_RATE";
    /** Parte del Seguro Social destinada a rentabilidad protegida. */
    public static final String PROTECTED_RETURN_EMPLOYER_RATE = "PROTECTED_RETURN_EMPLOYER_RATE";

    // --- Salud ---
    public static final String HEALTH_RATE = "HEALTH_RATE";

    // --- Seguro de cesantía (AFC) ---
    public static final String AFC_WORKER_RATE_INDEFINITE = "AFC_WORKER_RATE_INDEFINITE";
    public static final String AFC_EMPLOYER_RATE_INDEFINITE = "AFC_EMPLOYER_RATE_INDEFINITE";
    public static final String AFC_EMPLOYER_RATE_FIXED_TERM = "AFC_EMPLOYER_RATE_FIXED_TERM";
    public static final String AFC_EMPLOYER_RATE_INDEFINITE_11Y = "AFC_EMPLOYER_RATE_INDEFINITE_11Y";
    public static final String AFC_EMPLOYER_RATE_HOUSEHOLD = "AFC_EMPLOYER_RATE_HOUSEHOLD";

    // --- Topes imponibles (en UF) ---
    public static final String TAXABLE_CAP_AFP_UF = "TAXABLE_CAP_AFP_UF";
    public static final String TAXABLE_CAP_IPS_UF = "TAXABLE_CAP_IPS_UF";
    public static final String TAXABLE_CAP_AFC_UF = "TAXABLE_CAP_AFC_UF";
    /** Tope de la remuneración base para indemnizaciones (art. 172 CT). */
    public static final String SEVERANCE_CAP_UF = "SEVERANCE_CAP_UF";

    // --- Ingreso mínimo y gratificación ---
    public static final String MINIMUM_WAGE = "MINIMUM_WAGE";
    public static final String MINIMUM_WAGE_UNDER18_OVER65 = "MINIMUM_WAGE_UNDER18_OVER65";
    public static final String MINIMUM_WAGE_NON_REMUNERATIVE = "MINIMUM_WAGE_NON_REMUNERATIVE";
    public static final String GRATIFICATION_RATE = "GRATIFICATION_RATE";
    /** Tope anual de la gratificación del art. 50, en número de ingresos mínimos. */
    public static final String GRATIFICATION_CAP_IMM_YEAR = "GRATIFICATION_CAP_IMM_YEAR";

    // --- Jornada y horas extra ---
    public static final String WEEKLY_HOURS_MAX = "WEEKLY_HOURS_MAX";
    public static final String OVERTIME_SURCHARGE = "OVERTIME_SURCHARGE";

    // --- Asignación familiar (límite superior de renta y monto por carga) ---
    public static final String FAMILY_ALLOWANCE_A_LIMIT = "FAMILY_ALLOWANCE_A_LIMIT";
    public static final String FAMILY_ALLOWANCE_A_AMOUNT = "FAMILY_ALLOWANCE_A_AMOUNT";
    public static final String FAMILY_ALLOWANCE_B_LIMIT = "FAMILY_ALLOWANCE_B_LIMIT";
    public static final String FAMILY_ALLOWANCE_B_AMOUNT = "FAMILY_ALLOWANCE_B_AMOUNT";
    public static final String FAMILY_ALLOWANCE_C_LIMIT = "FAMILY_ALLOWANCE_C_LIMIT";
    public static final String FAMILY_ALLOWANCE_C_AMOUNT = "FAMILY_ALLOWANCE_C_AMOUNT";

    // --- Impuestos (consumidos por otros módulos) ---
    public static final String IDPC_RATE_GENERAL = "IDPC_RATE_GENERAL";
    public static final String IDPC_RATE_PROPYME = "IDPC_RATE_PROPYME";
    public static final String FEES_RETENTION_RATE = "FEES_RETENTION_RATE";

    /** Código de la tasa de cotización obligatoria (cargo trabajador) de una AFP. */
    public static String afpWorkerRate(String afpName) {
        return AFP_WORKER_RATE_PREFIX + normalizeAfp(afpName);
    }

    /** Normaliza el nombre de la AFP: "Plan Vital" → "PLANVITAL". */
    public static String normalizeAfp(String afpName) {
        if (afpName == null) {
            return "";
        }
        String n = java.text.Normalizer.normalize(afpName, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toUpperCase(java.util.Locale.ROOT)
                .replaceAll("[^A-Z]", "");
        return n.startsWith("AFP") ? n.substring(3) : n;
    }
}
