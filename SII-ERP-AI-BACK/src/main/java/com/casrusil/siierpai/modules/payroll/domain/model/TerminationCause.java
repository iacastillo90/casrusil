package com.casrusil.siierpai.modules.payroll.domain.model;

/**
 * Causales de término del contrato (Código del Trabajo) y si dan derecho a
 * indemnización por años de servicio (art. 163) y a la sustitutiva del aviso
 * previo (art. 161/162). El código LRE (1104) va entre paréntesis en el nombre
 * de la constante cuando aplica.
 */
public enum TerminationCause {
    /** Art. 159 N°1: mutuo acuerdo. */
    MUTUAL_AGREEMENT("159-1", false),
    /** Art. 159 N°2: renuncia del trabajador. */
    RESIGNATION("159-2", false),
    /** Art. 159 N°3: muerte del trabajador. */
    DEATH("159-3", false),
    /** Art. 159 N°4: vencimiento del plazo convenido. */
    END_OF_TERM("159-4", false),
    /** Art. 159 N°5: conclusión del trabajo o servicio. */
    END_OF_WORK("159-5", false),
    /** Art. 159 N°6: caso fortuito o fuerza mayor. */
    FORCE_MAJEURE("159-6", false),
    /** Art. 160: despido por causa imputable al trabajador. */
    DISCIPLINARY_DISMISSAL("160", false),
    /** Art. 161 inc. 1: necesidades de la empresa. */
    BUSINESS_NEEDS("161-1", true),
    /** Art. 161 inc. 2: desahucio del empleador. */
    EMPLOYER_NOTICE("161-2", true);

    private final String article;
    private final boolean severanceRight;

    TerminationCause(String article, boolean severanceRight) {
        this.article = article;
        this.severanceRight = severanceRight;
    }

    public String article() {
        return article;
    }

    /** Da derecho a indemnización por años de servicio y a la sustitutiva del aviso previo. */
    public boolean grantsSeverance() {
        return severanceRight;
    }
}
