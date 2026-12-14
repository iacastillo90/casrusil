package com.casrusil.siierpai.modules.integration_sii.domain.model;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Utilidades de RUT chileno para el certificado del firmante: normalización,
 * dígito verificador (módulo 11) y la convención del SII de que los RUT de
 * personas jurídicas parten en 50.000.000.
 */
public final class ChileanRut {

    /** Primer número de RUT que el SII asigna a personas jurídicas. */
    public static final long FIRST_LEGAL_ENTITY_NUMBER = 50_000_000L;

    /** RUT con o sin puntos: 1 a 3 dígitos, grupos de 3, guion y DV. */
    private static final Pattern RUT_IN_TEXT = Pattern.compile(
            "(?<![\\d.])(\\d{1,2}(?:\\.?\\d{3}){2})\\s*-\\s*([0-9kK])(?![0-9A-Za-z])");

    private ChileanRut() {
    }

    /**
     * Busca en un texto el primer RUT con dígito verificador correcto y lo devuelve
     * normalizado ({@code 12345678-K}).
     */
    public static Optional<String> findValid(String text) {
        if (text == null) {
            return Optional.empty();
        }
        Matcher m = RUT_IN_TEXT.matcher(text);
        while (m.find()) {
            String number = m.group(1).replace(".", "");
            String dv = m.group(2).toUpperCase(Locale.ROOT);
            if (isValid(number, dv)) {
                return Optional.of(stripLeadingZeros(number) + "-" + dv);
            }
        }
        return Optional.empty();
    }

    /** Normaliza un RUT ya conocido (sin puntos, DV en mayúscula). */
    public static String normalize(String rut) {
        if (rut == null) {
            return "";
        }
        String cleaned = rut.replace(".", "").replace(" ", "").trim().toUpperCase(Locale.ROOT);
        int dash = cleaned.lastIndexOf('-');
        if (dash > 0) {
            return stripLeadingZeros(cleaned.substring(0, dash)) + cleaned.substring(dash);
        }
        return cleaned;
    }

    /** true si el RUT tiene formato y dígito verificador correctos. */
    public static boolean isValid(String rut) {
        String n = normalize(rut);
        int dash = n.lastIndexOf('-');
        return dash > 0 && dash == n.length() - 2 && isValid(n.substring(0, dash), n.substring(dash + 1));
    }

    /** true si el número es de persona jurídica según la convención del SII (≥ 50.000.000). */
    public static boolean isLegalEntity(String rut) {
        String n = normalize(rut);
        int dash = n.lastIndexOf('-');
        if (dash <= 0) {
            return false;
        }
        try {
            return Long.parseLong(n.substring(0, dash)) >= FIRST_LEGAL_ENTITY_NUMBER;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** Dígito verificador módulo 11 de un número de RUT. */
    public static String computeDv(String number) {
        int sum = 0;
        int factor = 2;
        for (int i = number.length() - 1; i >= 0; i--) {
            sum += Character.digit(number.charAt(i), 10) * factor;
            factor = factor == 7 ? 2 : factor + 1;
        }
        int dv = 11 - (sum % 11);
        return dv == 11 ? "0" : dv == 10 ? "K" : String.valueOf(dv);
    }

    private static boolean isValid(String number, String dv) {
        if (number.isEmpty() || !number.chars().allMatch(Character::isDigit) || number.length() > 9) {
            return false;
        }
        return computeDv(number).equalsIgnoreCase(dv);
    }

    private static String stripLeadingZeros(String number) {
        String s = number.replaceFirst("^0+(?=\\d)", "");
        return s.isEmpty() ? "0" : s;
    }
}
