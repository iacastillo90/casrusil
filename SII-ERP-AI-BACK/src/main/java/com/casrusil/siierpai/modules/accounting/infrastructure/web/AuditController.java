package com.casrusil.siierpai.modules.accounting.infrastructure.web;

import com.casrusil.siierpai.modules.accounting.application.service.DuplicateInvoiceDetector;
import com.casrusil.siierpai.modules.accounting.application.service.SuspiciousAmountDetector;
import com.casrusil.siierpai.modules.accounting.domain.model.AuditAlert;
import com.casrusil.siierpai.modules.accounting.application.service.SiiAuditorService;
import com.casrusil.siierpai.modules.accounting.domain.dto.SiiAuditReportDTO;
import com.casrusil.siierpai.modules.accounting.infrastructure.web.dto.TaxReconciliationDetailDto;
import com.casrusil.siierpai.modules.invoicing.application.service.InvoiceProcessingErrorService;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Controlador REST para auditoría preventiva.
 */
@RestController
@RequestMapping("/api/v1/audit")
@PreAuthorize("hasAnyRole('ADMIN','AUDITOR')")
public class AuditController {

        /** Zona de negocio: el "período en curso" es el mes de Chile, no el de UTC. */
        static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Santiago");

        /** Tipo de alerta de un documento que la sincronización del RCV no pudo registrar (B06). */
        public static final String PROCESSING_ERROR_ALERT = "PROCESSING_ERROR";

        private final DuplicateInvoiceDetector duplicateDetector;
        private final SuspiciousAmountDetector suspiciousAmountDetector;
        private final InvoiceProcessingErrorService processingErrors;
        private final SiiAuditorService siiAuditorService;
        private final Clock clock;

        @Autowired
        public AuditController(DuplicateInvoiceDetector duplicateDetector,
                        SuspiciousAmountDetector suspiciousAmountDetector,
                        InvoiceProcessingErrorService processingErrors,
                        SiiAuditorService siiAuditorService) {
                this(duplicateDetector, suspiciousAmountDetector, processingErrors, siiAuditorService,
                                Clock.system(BUSINESS_ZONE));
        }

        AuditController(DuplicateInvoiceDetector duplicateDetector,
                        SuspiciousAmountDetector suspiciousAmountDetector,
                        InvoiceProcessingErrorService processingErrors,
                        SiiAuditorService siiAuditorService,
                        Clock clock) {
                this.duplicateDetector = duplicateDetector;
                this.suspiciousAmountDetector = suspiciousAmountDetector;
                this.processingErrors = processingErrors;
                this.siiAuditorService = siiAuditorService;
                this.clock = clock;
        }

        /**
         * Obtiene todas las alertas de auditoría.
         * 
         * GET /api/v1/audit/alerts
         */
        @GetMapping("/alerts")
        public ResponseEntity<Map<String, Object>> getAllAlerts() {
                List<AuditAlert> allAlerts = new ArrayList<>();

                // Detectar duplicados
                List<AuditAlert> duplicates = duplicateDetector.detectDuplicates(CompanyContext.requireCompanyId());
                allAlerts.addAll(duplicates);

                // Detectar montos sospechosos
                List<AuditAlert> suspicious = suspiciousAmountDetector
                                .detectSuspiciousAmounts(CompanyContext.requireCompanyId());
                allAlerts.addAll(suspicious);

                List<AuditAlertDto> dtos = new ArrayList<>(allAlerts.stream().map(this::toDto).toList());
                // B06: documentos del RCV que no se pudieron registrar (antes solo en el log).
                List<AuditAlertDto> processing = processingErrorAlerts(CompanyContext.requireCompanyId());
                dtos.addAll(processing);

                // Agrupar por severidad
                Map<String, Long> bySeverity = new HashMap<>();
                bySeverity.put("CRITICAL",
                                allAlerts.stream().filter(a -> a.getSeverity() == AuditAlert.Severity.CRITICAL)
                                                .count());
                bySeverity.put("WARNING",
                                allAlerts.stream().filter(a -> a.getSeverity() == AuditAlert.Severity.WARNING).count()
                                                + processing.size());
                bySeverity.put("INFO",
                                allAlerts.stream().filter(a -> a.getSeverity() == AuditAlert.Severity.INFO).count());

                Map<String, Object> response = new HashMap<>();
                response.put("totalAlerts", dtos.size());
                response.put("bySeverity", bySeverity);
                response.put("alerts", dtos);

                return ResponseEntity.ok(response);
        }

        /**
         * Obtiene solo alertas de duplicados.
         * 
         * GET /api/v1/audit/duplicates
         */
        @GetMapping("/duplicates")
        public ResponseEntity<List<AuditAlertDto>> getDuplicates() {
                List<AuditAlert> duplicates = duplicateDetector.detectDuplicates(CompanyContext.requireCompanyId());
                return ResponseEntity.ok(duplicates.stream().map(this::toDto).toList());
        }

        /**
         * Obtiene solo alertas de montos sospechosos.
         * 
         * GET /api/v1/audit/suspicious
         */
        @GetMapping("/suspicious")
        public ResponseEntity<List<AuditAlertDto>> getSuspicious() {
                List<AuditAlert> suspicious = suspiciousAmountDetector
                                .detectSuspiciousAmounts(CompanyContext.requireCompanyId());
                return ResponseEntity.ok(suspicious.stream().map(this::toDto).toList());
        }

        /**
         * Detalle de conciliación tributaria (RCV del SII contra las facturas del ERP).
         *
         * <p>F07: el período por omisión es el mes en curso (hora de Chile), no "2025-10".
         * Antes además devolvía dos filas inventadas; ahora cruza los datos reales con
         * {@link SiiAuditorService} y lista solo las diferencias. Sin sesión con el SII
         * responde 409 {@code SII_TOKEN_MISSING}.</p>
         *
         * GET /api/v1/audit/reconciliation?period=AAAA-MM
         */
        @GetMapping("/reconciliation")
        public ResponseEntity<List<TaxReconciliationDetailDto>> getTaxReconciliation(
                        @RequestParam(required = false) String period) {
                var companyId = CompanyContext.requireCompanyId();
                YearMonth target = resolvePeriod(period);

                SiiAuditReportDTO report = siiAuditorService.compareWithSii(companyId, target.getMonthValue(),
                                target.getYear());

                List<TaxReconciliationDetailDto> details = report.discrepancies().stream()
                                .map(d -> toReconciliationDto(target, d))
                                .toList();
                return ResponseEntity.ok(details);
        }

        /** Período pedido ("AAAA-MM") o, si no viene, el mes en curso en Chile. */
        YearMonth resolvePeriod(String period) {
                if (period == null || period.isBlank()) {
                        return YearMonth.now(clock.withZone(BUSINESS_ZONE));
                }
                try {
                        return YearMonth.parse(period.trim());
                } catch (DateTimeParseException e) {
                        throw new IllegalArgumentException(
                                        "El período debe tener el formato AAAA-MM (por ejemplo 2026-11).");
                }
        }

        private static TaxReconciliationDetailDto toReconciliationDto(YearMonth period,
                        SiiAuditReportDTO.DiscrepancyItem d) {
                BigDecimal sii = d.amountSii() != null ? d.amountSii() : BigDecimal.ZERO;
                BigDecimal erp = d.amountErp() != null ? d.amountErp() : BigDecimal.ZERO;
                return new TaxReconciliationDetailDto(
                                d.documentType() + "-" + d.folio() + "-" + d.rutCounterpart(),
                                period.toString(),
                                documentTypeName(d.documentType()),
                                d.folio(),
                                d.rutCounterpart(),
                                null, // El RCV y la comparación no traen la razón social de la contraparte.
                                sii,
                                erp,
                                d.type(),
                                sii.subtract(erp));
        }

        private static String documentTypeName(String code) {
                try {
                        return InvoiceType.fromCode(Integer.parseInt(code)).getDescription();
                } catch (RuntimeException e) {
                        return "Tipo " + code;
                }
        }

        /**
         * Genera un reporte completo de auditoría.
         * 
         * GET /api/v1/audit/report
         */
        @GetMapping("/report")
        public ResponseEntity<Map<String, Object>> generateReport() {
                List<AuditAlert> allAlerts = new ArrayList<>();
                allAlerts.addAll(duplicateDetector.detectDuplicates(CompanyContext.requireCompanyId()));
                allAlerts.addAll(suspiciousAmountDetector.detectSuspiciousAmounts(CompanyContext.requireCompanyId()));

                long criticalCount = allAlerts.stream().filter(a -> a.getSeverity() == AuditAlert.Severity.CRITICAL)
                                .count();
                long warningCount = allAlerts.stream().filter(a -> a.getSeverity() == AuditAlert.Severity.WARNING)
                                .count();

                List<AuditAlertDto> processing = processingErrorAlerts(CompanyContext.requireCompanyId());
                warningCount += processing.size();
                List<AuditAlertDto> dtos = new ArrayList<>(allAlerts.stream().map(this::toDto).toList());
                dtos.addAll(processing);

                boolean canClosePeriod = criticalCount == 0;

                Map<String, Object> report = new HashMap<>();
                report.put("totalIssues", dtos.size());
                report.put("criticalIssues", criticalCount);
                report.put("warnings", warningCount);
                report.put("canClosePeriod", canClosePeriod);
                report.put("recommendation", canClosePeriod
                                ? "El período puede cerrarse de forma segura."
                                : "Resolver problemas críticos antes de cerrar el período.");
                report.put("alerts", dtos);

                return ResponseEntity.ok(report);
        }

        /** Errores abiertos de procesos automáticos de facturación, como alertas (B06). */
        private List<AuditAlertDto> processingErrorAlerts(CompanyId companyId) {
                return processingErrors.open(companyId).stream()
                                .map(e -> new AuditAlertDto(
                                                e.id().toString(),
                                                PROCESSING_ERROR_ALERT,
                                                "WARNING",
                                                "Documento del SII no registrado: " + e.reference(),
                                                e.message(),
                                                e.id().toString(),
                                                "Revisa el documento y vuelve a sincronizar el RCV del período, "
                                                                + "o márcalo como resuelto en "
                                                                + "/api/v1/invoices/processing-errors."))
                                .toList();
        }

        private AuditAlertDto toDto(AuditAlert alert) {
                return new AuditAlertDto(
                                alert.getId().toString(),
                                alert.getType().toString(),
                                alert.getSeverity().toString(),
                                alert.getTitle(),
                                alert.getDescription(),
                                alert.getAffectedEntityId(),
                                alert.getSuggestedAction());
        }

        public record AuditAlertDto(
                        String id,
                        String type,
                        String severity,
                        String title,
                        String description,
                        String affectedEntityId,
                        String suggestedAction) {
        }
}
