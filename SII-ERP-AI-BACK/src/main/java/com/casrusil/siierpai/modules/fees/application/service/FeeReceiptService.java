package com.casrusil.siierpai.modules.fees.application.service;

import com.casrusil.siierpai.modules.fees.domain.model.FeeReceipt;
import com.casrusil.siierpai.modules.fees.domain.port.out.FeeReceiptRepository;
import com.casrusil.siierpai.modules.fees.domain.util.RetentionRateCalculator;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Year;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class FeeReceiptService {

    private static final Logger logger = LoggerFactory.getLogger(FeeReceiptService.class);
    /** Cuántos detalles de filas rechazadas o con aviso se devuelven al usuario. */
    private static final int MAX_DETAILS = 20;

    private final FeeReceiptRepository feeReceiptRepository;
    private final FeeReceiptParser feeReceiptParser;
    private final CompanyRepository companyRepository;

    public FeeReceiptService(FeeReceiptRepository feeReceiptRepository, FeeReceiptParser feeReceiptParser,
            CompanyRepository companyRepository) {
        this.feeReceiptRepository = feeReceiptRepository;
        this.feeReceiptParser = feeReceiptParser;
        this.companyRepository = companyRepository;
    }

    /**
     * Importa el registro de boletas de honorarios recibidas del SII.
     *
     * <p>Una boleta que ya está registrada (mismo folio y RUT del emisor) se omite, así que volver a
     * subir el mismo archivo no la duplica. Las filas que no se pueden leer se cuentan como errores
     * con su número de línea. Si el archivo no trae ninguna fila válida se responde 400.
     */
    @Transactional
    public ImportResult importFromCsv(InputStream inputStream, CompanyId companyId) throws IOException {
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new IllegalStateException("Empresa no encontrada"));

        FeeReceiptParser.ParseResult parsed = feeReceiptParser.parse(inputStream, companyId);
        List<String> details = new ArrayList<>();
        for (FeeReceiptParser.RejectedRow row : parsed.rejected()) {
            addDetail(details, "Línea " + row.line() + ": " + row.reason());
        }

        if (parsed.receipts().isEmpty()) {
            String reason = parsed.rejected().isEmpty()
                    ? "El archivo no trae boletas."
                    : "Ninguna fila se pudo leer. " + String.join(" | ", details);
            throw new IllegalArgumentException(reason);
        }

        String receiverRut = company.getRut() == null ? "" : company.getRut().replace(".", "").toUpperCase();
        List<FeeReceipt> toSave = new ArrayList<>();
        Set<String> seenInFile = new HashSet<>();
        int duplicates = 0;

        for (FeeReceipt r : parsed.receipts()) {
            String key = r.getFolio() + "|" + r.getIssuerRut();
            if (!seenInFile.add(key)
                    || feeReceiptRepository.findByCompanyIdAndFolioAndIssuerRut(companyId, r.getFolio(),
                            r.getIssuerRut()).isPresent()) {
                duplicates++;
                continue;
            }

            BigDecimal expectedRate = RetentionRateCalculator.getRate(Year.of(r.getIssueDate().getYear()));
            BigDecimal expectedRetention = r.getGrossAmount().multiply(expectedRate).setScale(0, RoundingMode.HALF_UP);
            // La boleta puede venir sin retención si la retuvo el propio prestador; eso no es un error,
            // pero una retención distinta a la tasa del año sí se avisa para que el contador la revise.
            if (r.getRetentionAmount().signum() != 0
                    && r.getRetentionAmount().subtract(expectedRetention).abs().compareTo(new BigDecimal(5)) > 0) {
                logger.warn("Retención distinta a la tasa del año en la boleta {}: se esperaba {}, viene {}",
                        r.getFolio(), expectedRetention, r.getRetentionAmount());
                addDetail(details, "Boleta " + r.getFolio() + ": la retención (" + r.getRetentionAmount()
                        + ") no calza con la tasa de " + r.getIssueDate().getYear() + " (" + expectedRetention + ")");
            }

            toSave.add(new FeeReceipt(r.getId(), r.getCompanyId(), r.getFolio(), r.getIssuerRut(), receiverRut,
                    r.getIssuerName(), r.getIssueDate(), r.getGrossAmount(), r.getRetentionAmount(),
                    r.getNetAmount(), r.getStatus()));
        }

        feeReceiptRepository.saveAll(toSave);

        String message = String.format("%d boletas importadas, %d ya estaban registradas y %d filas con errores.",
                toSave.size(), duplicates, parsed.rejected().size());
        return new ImportResult(toSave.size(), parsed.rejected().size(), message, duplicates, details);
    }

    public List<FeeReceipt> listByYear(CompanyId companyId, int year) {
        List<FeeReceipt> receipts = new ArrayList<>(feeReceiptRepository.findByCompanyIdAndYear(companyId, year));
        receipts.sort(Comparator.comparing(FeeReceipt::getIssueDate).reversed()
                .thenComparing(FeeReceipt::getFolio, Comparator.reverseOrder()));
        return receipts;
    }

    private void addDetail(List<String> details, String detail) {
        if (details.size() < MAX_DETAILS) {
            details.add(detail);
        }
    }

    public record ImportResult(int successCount, int errorCount, String message, int duplicateCount,
            List<String> details) {

        public ImportResult(int successCount, int errorCount, String message) {
            this(successCount, errorCount, message, 0, List.of());
        }
    }
}
