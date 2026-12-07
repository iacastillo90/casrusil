package com.casrusil.siierpai.modules.ai_assistant.domain.service;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Valida que cada monto que el asistente va a mostrar exista en la fuente.
 *
 * <p>La fuente son las salidas de las herramientas (datos de la empresa) y lo que el
 * propio usuario escribió. Un monto que no aparece en ninguna de las dos es una cifra
 * inventada o mal calculada y no se muestra.
 *
 * <p>Qué cuenta como monto en la respuesta:
 * <ul>
 * <li>cualquier cifra precedida de {@code $};</li>
 * <li>cifras con separador de miles ({@code 1.677.700} o {@code 1,677,700});</li>
 * <li>enteros de 5 o más dígitos sin separador ({@code 955700}).</li>
 * </ul>
 * No cuentan: RUT ({@code 76111111-6}), fechas ({@code 2026-12-05}, {@code 05/12/2026}),
 * porcentajes, ni números pequeños (folios, cantidades, años).
 */
public final class AmountVerifier {

    // RUT y fechas se enmascaran antes de buscar montos.
    private static final Pattern RUT = Pattern.compile("\\b\\d{1,2}\\.?\\d{3}\\.?\\d{3}-[\\dkK]\\b");
    private static final Pattern ISO_DATE = Pattern.compile("\\b\\d{4}-\\d{2}(-\\d{2})?\\b");
    private static final Pattern SLASH_DATE = Pattern.compile("\\b\\d{1,2}/\\d{1,2}/\\d{2,4}\\b");
    private static final Pattern PERCENT = Pattern.compile("\\d+([.,]\\d+)?\\s?%");

    private static final Pattern DOLLAR = Pattern.compile("\\$\\s?(-?\\d[\\d.,]*)");
    private static final Pattern THOUSANDS_DOT = Pattern.compile("(?<![\\d.,])-?\\d{1,3}(?:\\.\\d{3})+(?:,\\d+)?(?![\\d.,]*\\d)");
    private static final Pattern THOUSANDS_COMMA = Pattern.compile("(?<![\\d.,])-?\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?(?![\\d.,]*\\d)");
    private static final Pattern BIG_PLAIN = Pattern.compile("(?<![\\d.,])-?\\d{5,}(?![\\d.,]*\\d)");

    /** Números en datos de máquina (JSON / texto de herramientas): punto decimal. */
    private static final Pattern SOURCE_NUMBER = Pattern.compile("-?\\d+(?:\\.\\d+)?");

    private AmountVerifier() {
    }

    /** Resultado: montos encontrados en la respuesta y los que no tienen respaldo. */
    public record Result(Set<BigDecimal> amounts, Set<BigDecimal> unverified) {
        public boolean ok() {
            return unverified.isEmpty();
        }

        public boolean hasAmounts() {
            return !amounts.isEmpty();
        }
    }

    public static Result verify(String answer, Collection<String> toolOutputs, Collection<String> userTexts) {
        Set<BigDecimal> amounts = extractAmounts(answer);
        Set<BigDecimal> allowed = new HashSet<>();
        for (String s : toolOutputs) {
            allowed.addAll(extractSourceNumbers(s));
        }
        for (String s : userTexts) {
            allowed.addAll(extractAmounts(s));
            allowed.addAll(extractSourceNumbers(s));
        }
        Set<BigDecimal> unverified = new LinkedHashSet<>();
        for (BigDecimal a : amounts) {
            if (!allowed.contains(a)) {
                unverified.add(a);
            }
        }
        return new Result(amounts, unverified);
    }

    /** Montos (en valor absoluto, normalizados) que aparecen en un texto para el usuario. */
    public static Set<BigDecimal> extractAmounts(String text) {
        Set<BigDecimal> out = new LinkedHashSet<>();
        if (text == null || text.isBlank()) {
            return out;
        }
        String masked = mask(text);
        Matcher m = DOLLAR.matcher(masked);
        while (m.find()) {
            BigDecimal v = parseHuman(m.group(1));
            if (v != null) {
                out.add(v);
            }
        }
        for (Pattern p : List.of(THOUSANDS_DOT, THOUSANDS_COMMA, BIG_PLAIN)) {
            Matcher mm = p.matcher(masked);
            while (mm.find()) {
                BigDecimal v = parseHuman(mm.group());
                if (v != null) {
                    out.add(v);
                }
            }
        }
        return out;
    }

    /** Números de una salida de herramienta (formato máquina, punto decimal). */
    public static Set<BigDecimal> extractSourceNumbers(String text) {
        Set<BigDecimal> out = new HashSet<>();
        if (text == null) {
            return out;
        }
        Matcher m = SOURCE_NUMBER.matcher(text);
        while (m.find()) {
            try {
                out.add(normalize(new BigDecimal(m.group())));
            } catch (NumberFormatException ignored) {
                // no numérico
            }
        }
        return out;
    }

    private static String mask(String text) {
        String s = RUT.matcher(text).replaceAll(" ");
        s = ISO_DATE.matcher(s).replaceAll(" ");
        s = SLASH_DATE.matcher(s).replaceAll(" ");
        s = PERCENT.matcher(s).replaceAll(" ");
        return s;
    }

    /**
     * Interpreta una cifra escrita para personas: {@code 1.677.700}, {@code 1.677.700,5},
     * {@code 1,677,700}, {@code 1,677,700.5}, {@code 955700}.
     */
    static BigDecimal parseHuman(String token) {
        String t = token.trim();
        while (!t.isEmpty() && !Character.isDigit(t.charAt(t.length() - 1))) {
            t = t.substring(0, t.length() - 1);
        }
        if (t.isEmpty() || t.equals("-")) {
            return null;
        }
        String normalized;
        if (t.matches("-?\\d{1,3}(\\.\\d{3})+(,\\d+)?")) {
            normalized = t.replace(".", "").replace(',', '.');
        } else if (t.matches("-?\\d{1,3}(,\\d{3})+(\\.\\d+)?")) {
            normalized = t.replace(",", "");
        } else if (t.matches("-?\\d+,\\d{1,2}")) {
            normalized = t.replace(',', '.');
        } else if (t.matches("-?\\d+(\\.\\d+)?")) {
            normalized = t;
        } else {
            return null;
        }
        try {
            return normalize(new BigDecimal(normalized));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static BigDecimal normalize(BigDecimal v) {
        BigDecimal abs = v.abs().stripTrailingZeros();
        return abs.scale() < 0 ? abs.setScale(0) : abs;
    }
}
