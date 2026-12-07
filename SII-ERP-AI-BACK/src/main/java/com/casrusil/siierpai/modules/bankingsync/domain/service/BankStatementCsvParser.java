package com.casrusil.siierpai.modules.bankingsync.domain.service;

import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Lee una cartola bancaria en CSV (la que descargan los bancos chilenos desde
 * su sitio, guardada como CSV).
 *
 * <p>La primera fila es el encabezado. Columnas reconocidas (sin importar
 * mayúsculas ni tildes):</p>
 * <ul>
 * <li><b>fecha</b> (obligatoria): dd-MM-yyyy, dd/MM/yyyy o yyyy-MM-dd;</li>
 * <li><b>descripcion</b>, <b>glosa</b> o <b>detalle</b>;</li>
 * <li><b>monto</b> (con signo: negativo = egreso) o bien <b>cargo</b> y
 * <b>abono</b> en columnas separadas;</li>
 * <li><b>id</b>, <b>documento</b>, <b>n operacion</b> u <b>operacion</b>
 * (opcional): identificador del banco.</li>
 * </ul>
 *
 * <p>Separador {@code ;} o {@code ,}. Montos en formato chileno
 * ({@code 1.234.567}, {@code -150.000}, {@code 1.234,50}) o simple
 * ({@code 1234567}). Sin columna de id, el identificador es una huella de
 * fecha + descripción + monto + orden de aparición, para que reimportar la misma
 * cartola no duplique movimientos.</p>
 */
public final class BankStatementCsvParser {

    public static final int MAX_ROWS = 5000;

    /** Estrictos: 31-02 es un error, no el 28 de febrero. */
    private static final List<DateTimeFormatter> DATE_FORMATS = java.util.stream.Stream.of(
            "dd-MM-uuuu", "dd/MM/uuuu", "uuuu-MM-dd", "d-M-uuuu", "d/M/uuuu")
            .map(p -> DateTimeFormatter.ofPattern(p).withResolverStyle(java.time.format.ResolverStyle.STRICT))
            .toList();

    private BankStatementCsvParser() {
    }

    /** Un movimiento de la cartola. */
    public record Row(int line, String transactionId, LocalDate date, String description, BigDecimal amount) {
    }

    public static List<Row> parse(String content) {
        if (content == null || content.isBlank()) {
            throw new UnprocessableEntityException("La cartola está vacía");
        }
        if (content.charAt(0) == '﻿') {
            content = content.substring(1);
        }
        List<String> lines;
        try (BufferedReader reader = new BufferedReader(new StringReader(content))) {
            lines = reader.lines().filter(l -> !l.isBlank()).toList();
        } catch (IOException e) {
            throw new UnprocessableEntityException("No se pudo leer la cartola");
        }
        if (lines.size() < 2) {
            throw new UnprocessableEntityException("La cartola no tiene movimientos (solo encabezado)");
        }
        if (lines.size() - 1 > MAX_ROWS) {
            throw new UnprocessableEntityException("La cartola supera " + MAX_ROWS + " movimientos: divídela por mes");
        }
        char separator = lines.get(0).chars().filter(c -> c == ';').count() >= 1 ? ';' : ',';
        Map<String, Integer> header = header(split(lines.get(0), separator));

        Integer date = find(header, "fecha", "fecha movimiento", "fecha operacion");
        Integer description = find(header, "descripcion", "glosa", "detalle", "descripcion movimiento");
        Integer amount = find(header, "monto", "importe");
        Integer debit = find(header, "cargo", "cargos", "debito", "giros");
        Integer credit = find(header, "abono", "abonos", "credito", "depositos");
        Integer id = find(header, "id", "documento", "n operacion", "n de operacion", "numero operacion",
                "operacion", "n documento");
        if (date == null) {
            throw new UnprocessableEntityException("La cartola debe tener una columna 'fecha'");
        }
        if (amount == null && (debit == null || credit == null)) {
            throw new UnprocessableEntityException(
                    "La cartola debe tener una columna 'monto' o las columnas 'cargo' y 'abono'");
        }

        List<Row> rows = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        Map<String, Integer> occurrences = new HashMap<>();
        for (int i = 1; i < lines.size(); i++) {
            int lineNumber = i + 1;
            List<String> cells = split(lines.get(i), separator);
            try {
                LocalDate d = parseDate(cell(cells, date));
                String desc = description != null ? cell(cells, description).trim() : "";
                BigDecimal value;
                if (amount != null) {
                    value = parseAmount(cell(cells, amount));
                } else {
                    BigDecimal out = parseAmountOrZero(cell(cells, debit)).abs();
                    BigDecimal in = parseAmountOrZero(cell(cells, credit)).abs();
                    value = in.subtract(out);
                }
                if (value.signum() == 0) {
                    errors.add("línea " + lineNumber + ": monto 0");
                    continue;
                }
                String txId = id != null ? cell(cells, id).trim() : "";
                if (txId.isEmpty()) {
                    String base = d + "|" + desc + "|" + value.stripTrailingZeros().toPlainString();
                    int n = occurrences.merge(base, 1, Integer::sum);
                    txId = "csv-" + sha256(base + "|" + n).substring(0, 32);
                }
                rows.add(new Row(lineNumber, truncate(txId, 255), d, truncate(desc, 255), value));
            } catch (IllegalArgumentException | DateTimeParseException e) {
                errors.add("línea " + lineNumber + ": " + e.getMessage());
            }
            if (errors.size() > 20) {
                break;
            }
        }
        if (!errors.isEmpty()) {
            throw new UnprocessableEntityException("No se importó la cartola: " + String.join("; ", errors));
        }
        return rows;
    }

    private static Map<String, Integer> header(List<String> cells) {
        Map<String, Integer> map = new HashMap<>();
        for (int i = 0; i < cells.size(); i++) {
            map.putIfAbsent(normalize(cells.get(i)), i);
        }
        return map;
    }

    private static Integer find(Map<String, Integer> header, String... names) {
        for (String name : names) {
            Integer index = header.get(name);
            if (index != null) {
                return index;
            }
        }
        return null;
    }

    static String normalize(String value) {
        String n = Normalizer.normalize(value == null ? "" : value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replace("°", " ").replace("º", " ").replace(".", " ").replace("_", " ")
                .replaceAll("\\s+", " ")
                .trim();
        return n.replaceAll("^\"|\"$", "").trim();
    }

    private static String cell(List<String> cells, int index) {
        return index < cells.size() ? cells.get(index) : "";
    }

    /** Separa una línea respetando comillas dobles. */
    static List<String> split(String line, char separator) {
        List<String> cells = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"');
                    i++;
                } else {
                    quoted = !quoted;
                }
            } else if (c == separator && !quoted) {
                cells.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        cells.add(current.toString());
        return cells;
    }

    static LocalDate parseDate(String value) {
        String v = value == null ? "" : value.trim();
        if (v.length() > 10) {
            v = v.substring(0, 10).trim();
        }
        for (DateTimeFormatter format : DATE_FORMATS) {
            try {
                return LocalDate.parse(v, format);
            } catch (DateTimeParseException ignored) {
                // siguiente formato
            }
        }
        throw new IllegalArgumentException("fecha inválida '" + value + "'");
    }

    private static BigDecimal parseAmountOrZero(String value) {
        return value == null || value.isBlank() ? BigDecimal.ZERO : parseAmount(value);
    }

    /** Montos chilenos: punto de miles, coma decimal; también acepta "1234.50" sin miles. */
    static BigDecimal parseAmount(String value) {
        String v = value == null ? "" : value.trim().replace("$", "").replace(" ", "").replace(" ", "");
        if (v.isEmpty()) {
            throw new IllegalArgumentException("monto vacío");
        }
        boolean negative = v.startsWith("-") || (v.startsWith("(") && v.endsWith(")"));
        v = v.replace("-", "").replace("(", "").replace(")", "").replace("+", "");
        if (v.contains(",")) {
            v = v.replace(".", "").replace(",", ".");
        } else if (v.matches("\\d{1,3}(\\.\\d{3})+")) {
            v = v.replace(".", "");
        }
        if (!v.matches("\\d+(\\.\\d+)?")) {
            throw new IllegalArgumentException("monto inválido '" + value + "'");
        }
        BigDecimal amount = new BigDecimal(v);
        return negative ? amount.negate() : amount;
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
