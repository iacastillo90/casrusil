package com.casrusil.siierpai.shared.domain.valueobject;

/**
 * Utilidades para el RUT chileno: normalización y dígito verificador (módulo 11).
 */
public final class Rut {

    private Rut() {
    }

    /** Quita puntos, guion y espacios, y deja la K en mayúscula: "76.123.456-k" → "76123456K". */
    public static String normalize(String rut) {
        if (rut == null) {
            return "";
        }
        return rut.replaceAll("[.\\-\\s]", "").toUpperCase();
    }

    /**
     * Formato canónico con que se guarda un RUT: sin puntos, con guion y K mayúscula
     * ("76.123.456-k" → "76123456-K"). Es el mismo formato que usa el SII en los XML.
     */
    public static String format(String rut) {
        String clean = normalize(rut);
        if (clean.length() < 2) {
            return clean;
        }
        return clean.substring(0, clean.length() - 1) + "-" + clean.charAt(clean.length() - 1);
    }

    /** true si el RUT tiene cuerpo numérico y su dígito verificador es correcto. */
    public static boolean isValid(String rut) {
        String clean = normalize(rut);
        if (clean.length() < 2 || clean.length() > 10) {
            return false;
        }
        String body = clean.substring(0, clean.length() - 1);
        char dv = clean.charAt(clean.length() - 1);
        if (!body.chars().allMatch(Character::isDigit)) {
            return false;
        }
        return computeDv(body) == dv;
    }

    /** true si ambos RUT representan el mismo número, sin importar el formato. */
    public static boolean sameRut(String a, String b) {
        String na = normalize(a);
        return !na.isEmpty() && na.equals(normalize(b));
    }

    static char computeDv(String body) {
        int sum = 0;
        int factor = 2;
        for (int i = body.length() - 1; i >= 0; i--) {
            sum += (body.charAt(i) - '0') * factor;
            factor = factor == 7 ? 2 : factor + 1;
        }
        int rest = 11 - (sum % 11);
        if (rest == 11) {
            return '0';
        }
        if (rest == 10) {
            return 'K';
        }
        return (char) ('0' + rest);
    }
}
