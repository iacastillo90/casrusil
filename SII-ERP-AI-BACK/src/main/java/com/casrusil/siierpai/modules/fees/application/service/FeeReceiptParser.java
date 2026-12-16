package com.casrusil.siierpai.modules.fees.application.service;

import com.casrusil.siierpai.modules.fees.domain.model.FeeReceipt;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * Lee el CSV de boletas de honorarios recibidas que descarga el SII.
 *
 * <p>Cada fila que no se puede leer queda en {@link ParseResult#rejected()} con su número de
 * línea y el motivo, en vez de perderse en silencio o de inventar datos (antes una fecha vacía
 * pasaba a ser la de hoy y un folio vacío pasaba a ser 0).
 */
@Service
public class FeeReceiptParser {

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public record RejectedRow(long line, String reason) {
    }

    public record ParseResult(List<FeeReceipt> receipts, List<RejectedRow> rejected) {
    }

    public ParseResult parse(InputStream inputStream, CompanyId companyId) throws IOException {
        String content = decode(inputStream.readAllBytes());
        if (!content.isEmpty() && content.charAt(0) == '﻿') {
            content = content.substring(1);
        }

        CSVFormat format = CSVFormat.Builder.create()
                .setDelimiter(';')
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreHeaderCase(true)
                .setTrim(true)
                .setIgnoreEmptyLines(true)
                .setAllowMissingColumnNames(true)
                .build();

        List<FeeReceipt> receipts = new ArrayList<>();
        List<RejectedRow> rejected = new ArrayList<>();

        try (CSVParser csvParser = new CSVParser(new StringReader(content), format)) {
            if (csvParser.getHeaderMap() == null || csvParser.getHeaderMap().isEmpty()) {
                throw new IllegalArgumentException("El archivo no trae encabezados");
            }
            boolean hasAmounts = hasAny(csvParser, "Monto Bruto", "Honorario Bruto", "Bruto");
            boolean hasIssuer = hasAny(csvParser, "Rut Emisor", "Rut Prestador", "Rut");
            if (!hasAmounts || !hasIssuer) {
                throw new IllegalArgumentException(
                        "El archivo no parece el registro de boletas de honorarios del SII: faltan las columnas"
                                + " del RUT del emisor o del monto bruto. Use el CSV separado por punto y coma.");
            }

            for (CSVRecord record : csvParser) {
                long line = record.getRecordNumber() + 1;
                if (isTotalsOrBlank(record)) {
                    continue;
                }
                try {
                    receipts.add(toReceipt(record, companyId));
                } catch (IllegalArgumentException | DateTimeParseException e) {
                    rejected.add(new RejectedRow(line, e.getMessage()));
                }
            }
        }
        return new ParseResult(receipts, rejected);
    }

    private FeeReceipt toReceipt(CSVRecord record, CompanyId companyId) {
        String folioText = required(get(record, "N° Boleta", "Folio", "N°", "Nro"), "folio");
        Long folio;
        try {
            folio = Long.parseLong(folioText.replace(".", ""));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("folio inválido: " + folioText);
        }
        if (folio <= 0) {
            throw new IllegalArgumentException("folio inválido: " + folioText);
        }

        String issuerRut = normalizeRut(required(get(record, "Rut Emisor", "Rut Prestador", "Rut"), "RUT del emisor"));
        String issuerName = get(record, "Razon Social", "Razón Social", "Nombre Prestador", "Nombre");
        String dateText = required(get(record, "Fecha Boleta", "Fecha Docto", "Fecha"), "fecha");
        LocalDate date;
        try {
            date = LocalDate.parse(dateText.split(" ")[0], DATE_FORMATTER);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("fecha inválida: " + dateText + " (se espera dd/mm/aaaa)");
        }

        BigDecimal gross = amount(get(record, "Monto Bruto", "Honorario Bruto", "Bruto"), "monto bruto");
        BigDecimal retention = amount(get(record, "Retencion", "Retención", "Ret. Impto.", "Retencion Receptor"),
                "retención");
        BigDecimal net = amount(get(record, "Monto Liquido", "Monto Líquido", "Honorario Liquido", "Liquido"),
                "monto líquido");
        if (gross.signum() <= 0) {
            throw new IllegalArgumentException("monto bruto debe ser mayor que cero");
        }
        if (net.signum() == 0) {
            net = gross.subtract(retention);
        }

        String estado = get(record, "Estado", "Est.");
        boolean nullified = estado != null && estado.toUpperCase().contains("ANUL");

        FeeReceipt receipt = FeeReceipt.create(companyId, folio, issuerRut, "SELF", issuerName, date, gross,
                retention, net);
        if (nullified) {
            receipt = new FeeReceipt(receipt.getId(), receipt.getCompanyId(), receipt.getFolio(),
                    receipt.getIssuerRut(), receipt.getReceiverRut(), receipt.getIssuerName(),
                    receipt.getIssueDate(), receipt.getGrossAmount(), receipt.getRetentionAmount(),
                    receipt.getNetAmount(), FeeReceipt.Status.NULLIFIED);
        }
        return receipt;
    }

    /** El SII exporta en ISO-8859-1, pero un archivo guardado de nuevo desde Excel puede venir en UTF-8. */
    static String decode(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException e) {
            return new String(bytes, StandardCharsets.ISO_8859_1);
        }
    }

    static String normalizeRut(String rut) {
        String clean = rut.replace(".", "").replace(" ", "").toUpperCase();
        if (!clean.matches("\\d{1,8}-[\\dK]")) {
            throw new IllegalArgumentException("RUT del emisor inválido: " + rut);
        }
        return clean;
    }

    private boolean isTotalsOrBlank(CSVRecord record) {
        String first = record.size() > 0 ? record.get(0) : "";
        if (first != null && first.trim().toUpperCase().startsWith("TOTAL")) {
            return true;
        }
        for (String value : record) {
            if (value != null && !value.isBlank()) {
                return false;
            }
        }
        return true;
    }

    private boolean hasAny(CSVParser parser, String... headers) {
        for (String header : parser.getHeaderNames()) {
            for (String candidate : headers) {
                if (header != null && header.trim().equalsIgnoreCase(candidate)) {
                    return true;
                }
            }
        }
        return false;
    }

    private String get(CSVRecord record, String... headers) {
        for (String header : headers) {
            if (record.isMapped(header) && record.isSet(header)) {
                String value = record.get(header);
                if (value != null && !value.isBlank()) {
                    return value.trim();
                }
            }
        }
        return null;
    }

    private String required(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("falta " + field);
        }
        return value;
    }

    private BigDecimal amount(String value, String field) {
        if (value == null || value.isBlank()) {
            return BigDecimal.ZERO;
        }
        String clean = value.trim().replace("$", "").replace(" ", "").replace(".", "").replace(",", ".");
        try {
            return new BigDecimal(clean);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(field + " inválido: " + value);
        }
    }
}
