package com.casrusil.siierpai.modules.fees.application.service;

import com.casrusil.siierpai.modules.fees.domain.model.FeeReceipt;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

@Service
public class FeeReceiptParser {

    private static final Logger logger = LoggerFactory.getLogger(FeeReceiptParser.class);
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /**
     * Parsea un archivo CSV de Boletas de Honorarios Recibidas.
     * Soporta diferentes formatos de encabezado típicos del SII.
     */
    public List<FeeReceipt> parse(InputStream inputStream, CompanyId companyId) throws Exception {
        return parseWithErrors(inputStream, companyId).receipts();
    }

    /** Boletas leídas y filas rechazadas (con su motivo, en español). */
    public record ParseResult(List<FeeReceipt> receipts, List<String> errors) {
    }

    /**
     * Igual que {@link #parse}, pero devuelve también las filas rechazadas. Una fila
     * sin folio reconocible o sin fecha no se guarda (antes quedaba con folio 0 y
     * fecha de hoy: B9).
     */
    public ParseResult parseWithErrors(InputStream inputStream, CompanyId companyId) throws Exception {
        // Configuramos formato flexible
        CSVFormat format = CSVFormat.Builder.create()
                .setDelimiter(';')
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreHeaderCase(true)
                .setTrim(true)
                .setIgnoreEmptyLines(true)
                .build();

        List<FeeReceipt> feeReceipts = new ArrayList<>();
        List<String> errors = new ArrayList<>();

        // SII suele usar ISO-8859-1
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(inputStream, StandardCharsets.ISO_8859_1));
                CSVParser csvParser = new CSVParser(reader, format)) {

            for (CSVRecord record : csvParser) {
                try {
                    // Validar si es una línea válida (a veces hay totales al final)
                    if (!record.isConsistent() || record.size() < 5) {
                        continue;
                    }

                    // Intentamos mapear columnas por nombres comunes
                    // Folio
                    String folioRaw = getWithFallback(record, FOLIO_HEADERS);
                    Long folio = parseFolio(folioRaw);
                    if (folio == null) {
                        errors.add("Fila " + (record.getRecordNumber() + 1) + ": "
                                + (folioRaw == null
                                        ? "no se encontró la columna del número de boleta (folio)"
                                        : "número de boleta no válido: \"" + folioRaw + "\"")
                                + ". La fila no se importó.");
                        continue;
                    }

                    // Estado (solo procesamos Vigentes)
                    String estado = getWithFallback(record, "Estado", "Est.");
                    if (estado != null && estado.contains("Anul")) {
                        // Podríamos importarlas marcadas como nulas
                    }
                    boolean isNullified = estado != null && estado.toUpperCase().contains("ANUL");

                    // Rut Emisor (Prestador)
                    String issuerRut = getWithFallback(record, "Rut Emisor", "Rut Prestador", "Rut");
                    String issuerName = getWithFallback(record, "Razon Social", "Nombre Prestador", "Nombre");

                    // Fecha
                    String dateStr = getWithFallback(record, "Fecha Boleta", "Fecha Docto", "Fecha Emision", "Fecha");
                    LocalDate date = parseDate(dateStr);
                    if (date == null) {
                        errors.add("Fila " + (record.getRecordNumber() + 1) + " (boleta " + folio
                                + "): falta la fecha de emisión. La fila no se importó.");
                        continue;
                    }

                    // Montos
                    BigDecimal grossAmount = parseAmount(
                            getWithFallback(record, "Monto Bruto", "Honorario Bruto", "Bruto"));
                    BigDecimal retentionAmount = parseAmount(
                            getWithFallback(record, "Retencion", "Ret. Impto.", "Retención"));
                    BigDecimal netAmount = parseAmount(
                            getWithFallback(record, "Monto Liquido", "Honorario Liquido", "Liquido"));

                    // Como son RECIBIDAS, el receptor es mi empresa (companyId)
                    // Pero necesitamos el RUT de mi empresa.
                    // Como el parser solo recibe CompanyId, asumimos que el servicio orquestador
                    // pondrá el RUT correcto si se necesitara persistir string.
                    // En el modelo FeeReceipt guardamos issuerRut (prestador) y receiverRut
                    // (nosotros).
                    // Para receiverRut, usaremos "SELF" o lo dejaremos pendiente, pero el Entity
                    // tiene receiverRut.
                    // Mejor pasar companyRut al parser o dejarlo vacio y llenarlo despues.
                    // Simplificaremos usando el ID.

                    FeeReceipt receipt = FeeReceipt.create(
                            companyId,
                            folio,
                            issuerRut,
                            "SELF",
                            issuerName,
                            date,
                            grossAmount,
                            retentionAmount,
                            netAmount);

                    if (isNullified) {
                        // Re-crear con Status NULLIFIED
                        receipt = new FeeReceipt(receipt.getId(), receipt.getCompanyId(), receipt.getFolio(),
                                receipt.getIssuerRut(), receipt.getReceiverRut(), receipt.getIssuerName(),
                                receipt.getIssueDate(), receipt.getGrossAmount(), receipt.getRetentionAmount(),
                                receipt.getNetAmount(), FeeReceipt.Status.NULLIFIED);
                    }

                    feeReceipts.add(receipt);

                } catch (Exception e) {
                    logger.warn("Skipping row {}: {}", record.getRecordNumber(), e.getMessage());
                    errors.add("Fila " + (record.getRecordNumber() + 1) + ": no se pudo leer ("
                            + e.getMessage() + "). La fila no se importó.");
                }
            }
        }
        return new ParseResult(feeReceipts, errors);
    }

    /** Encabezados conocidos del número de boleta (se comparan normalizados). */
    private static final String[] FOLIO_HEADERS = {
            "N° Boleta", "Nº Boleta", "No Boleta", "Nro Boleta", "Nro. Boleta", "Numero Boleta",
            "Número Boleta", "N° BHE", "Folio", "N°", "Nº", "Nro", "Numero", "Número" };

    private String getWithFallback(CSVRecord record, String... headers) {
        for (String header : headers) {
            try {
                if (record.isMapped(header)) {
                    return record.get(header);
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
        // Segundo intento: comparar encabezados normalizados (sin tildes, signos
        // ni espacios), para "Nro. Boleta", "NÂ° Boleta" (UTF-8 leído como Latin-1), etc.
        java.util.Map<String, Integer> headerMap = record.getParser().getHeaderMap();
        if (headerMap != null) {
            for (String header : headers) {
                String wanted = normalizeHeader(header);
                for (java.util.Map.Entry<String, Integer> e : headerMap.entrySet()) {
                    if (normalizeHeader(e.getKey()).equals(wanted) && e.getValue() < record.size()) {
                        return record.get(e.getValue());
                    }
                }
            }
        }
        // Fallback: try default headers if map fails or scan headers
        // Just return null if not found
        return null;
    }

    static String normalizeHeader(String header) {
        if (header == null) {
            return "";
        }
        String n = java.text.Normalizer.normalize(header.replace("Â", ""), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^a-z0-9]", "");
        // "n°", "nº", "no", "nro", "numero" son todos "número"
        return n.replaceFirst("^(numero|nro|no|n)(?=boleta|bhe|$)", "num");
    }

    /** Folio positivo, o null si falta o no es un número (nunca 0). */
    static Long parseFolio(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String digits = value.trim().replace(".", "");
        if (!digits.matches("\\d+")) {
            return null;
        }
        long folio = Long.parseLong(digits);
        return folio > 0 ? folio : null;
    }

    private BigDecimal parseAmount(String value) {
        if (value == null || value.trim().isEmpty())
            return BigDecimal.ZERO;
        return new BigDecimal(value.trim().replace(".", "").replace(",", "."));
    }

    private LocalDate parseDate(String value) {
        if (value == null || value.isBlank())
            return null;
        // A veces viene "dd/MM/yyyy HH:mm:ss"
        String cleanValue = value.split(" ")[0];
        return LocalDate.parse(cleanValue, DATE_FORMATTER);
    }
}
