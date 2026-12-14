package com.casrusil.siierpai.shared.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;

/**
 * Montos en pesos chilenos para mensajes al usuario: {@code $1.190.000}, sin decimales,
 * con punto de miles y signo menos delante del peso ({@code -$500.000}).
 */
public final class ClpFormat {

    private ClpFormat() {
    }

    public static String format(BigDecimal amount) {
        if (amount == null) {
            return "$0";
        }
        DecimalFormatSymbols symbols = new DecimalFormatSymbols();
        symbols.setGroupingSeparator('.');
        DecimalFormat format = new DecimalFormat("#,##0", symbols);
        BigDecimal rounded = amount.setScale(0, RoundingMode.HALF_UP);
        String digits = format.format(rounded.abs());
        return (rounded.signum() < 0 ? "-$" : "$") + digits;
    }
}
