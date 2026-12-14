package com.casrusil.siierpai.modules.accounting.infrastructure.web;

import com.casrusil.siierpai.modules.accounting.application.service.*;
import com.casrusil.siierpai.modules.accounting.domain.dto.SiiAuditReportDTO;
import com.casrusil.siierpai.modules.accounting.domain.model.*;
import com.casrusil.siierpai.modules.accounting.domain.service.AnomalyDetectionService;
import com.casrusil.siierpai.modules.accounting.domain.service.BalanceSheetService;
import com.casrusil.siierpai.modules.accounting.domain.service.F29CalculatorService;
import com.casrusil.siierpai.modules.accounting.infrastructure.web.dto.ComplianceDashboardDTO;
import com.casrusil.siierpai.modules.accounting.infrastructure.web.dto.ReconciliationStatsDTO;
import com.casrusil.siierpai.modules.sustainability.infrastructure.adapter.in.rest.dto.GreenPassportDTO;
import com.casrusil.siierpai.modules.sustainability.domain.port.out.GreenMetricsRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import java.math.RoundingMode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import com.casrusil.siierpai.modules.compliance.application.service.AcuseReciboAlertService;
import com.casrusil.siierpai.modules.compliance.infrastructure.persistence.repository.TaxParameterJpaRepository;
import com.casrusil.siierpai.modules.compliance.infrastructure.persistence.entity.TaxParameterEntity;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 🧠 FERRARI ENGINE PHASE 4: Centro de Inteligencia Unificado.
 * 
 * <p>
 * NOTA: Este controlador ha sido refactorizado para removir dependencias del
 * banking module (banking module fue removido para evitar conflicto de entidades
 * con bankingsync module). Las estadísticas de conciliación no se informan
 * (null + advertencia) hasta que exista un servicio de conciliación real.
 * 
 * @since 2.0 - Ferrari Engine Refactoring
 */
@RestController
@RequestMapping("/api/v1/compliance")
@Tag(name = "Compliance Center", description = "Centro de Inteligencia Financiera y Tributaria")
@PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT','AUDITOR')")
public class ComplianceController {

    private static final Logger log = LoggerFactory.getLogger(ComplianceController.class);

    private final SiiAuditorService siiAuditorService;
    private final AnomalyDetectionService anomalyDetectionService;
    private final F29CalculatorService f29CalculatorService;
    private final TaxAuditService taxAuditService;
    private final GreenMetricsRepository greenMetricsRepository;
    private final BalanceSheetService balanceSheetService;
    private final AcuseReciboAlertService acuseScheduler;
    private final TaxParameterJpaRepository taxRepo;
    private final com.casrusil.siierpai.modules.accounting.domain.service.FinancialHealthService financialHealthService;

    public ComplianceController(
            SiiAuditorService siiAuditorService,
            AnomalyDetectionService anomalyDetectionService,
            F29CalculatorService f29CalculatorService,
            TaxAuditService taxAuditService,
            GreenMetricsRepository greenMetricsRepository,
            BalanceSheetService balanceSheetService,
            AcuseReciboAlertService acuseScheduler,
            TaxParameterJpaRepository taxRepo,
            com.casrusil.siierpai.modules.accounting.domain.service.FinancialHealthService financialHealthService) {
        this.siiAuditorService = siiAuditorService;
        this.anomalyDetectionService = anomalyDetectionService;
        this.f29CalculatorService = f29CalculatorService;
        this.taxAuditService = taxAuditService;
        this.greenMetricsRepository = greenMetricsRepository;
        this.balanceSheetService = balanceSheetService;
        this.acuseScheduler = acuseScheduler;
        this.taxRepo = taxRepo;
        this.financialHealthService = financialHealthService;
    }

    @GetMapping("/dashboard")
    @PreAuthorize("hasRole('ADMIN') or hasRole('ACCOUNTANT')")
    @Operation(summary = "🧠 Obtiene el Dashboard Unificado Ferrari Engine")
    public ResponseEntity<ComplianceDashboardDTO> getComplianceDashboard(
            @RequestParam(value = "period", required = false) YearMonth period) {

        if (period == null)
            period = YearMonth.now();
        final YearMonth selectedPeriod = period;
        final CompanyId companyId = com.casrusil.siierpai.shared.infrastructure.context.CompanyContext
                .requireCompanyId();

        // B13: antes las tres consultas corrían en paralelo dentro de un
        // StructuredTaskScope.ShutdownOnFailure. Si una fallaba (p. ej. la
        // comparación con el SII sin token), el scope interrumpía a las otras en
        // medio de su consulta JDBC ("Closed by interrupt") y todo terminaba en 500.
        // Ahora cada sección se calcula por separado; la que no está disponible
        // queda en null y se explica en "warnings", sin tumbar el resto.
        List<String> warnings = new java.util.ArrayList<>();

        SiiAuditReportDTO siiReport = section(warnings, "Comparación con el SII",
                () -> siiAuditorService.compareWithSii(
                        companyId, selectedPeriod.getMonthValue(), selectedPeriod.getYear()));

        DraftF29 draftF29 = section(warnings, "Borrador del F29",
                () -> f29CalculatorService.calculateDraftF29(companyId, selectedPeriod));
        F29Report f29Report = draftF29 != null ? draftF29.report() : null;

        TaxAuditReport taxReport = section(warnings, "Auditoría contable",
                () -> taxAuditService.performAudit(companyId, selectedPeriod.getYear(),
                        selectedPeriod.getMonthValue(), java.util.Collections.emptyList()));

        List<AnomalyWarning> anomalies = f29Report == null ? List.of()
                : java.util.Objects.requireNonNullElse(section(warnings, "Detección de anomalías",
                        () -> anomalyDetectionService.detectAllAnomalies(companyId, selectedPeriod, f29Report)),
                        List.of());

        GreenPassportDTO greenPassport = section(warnings, "Pasaporte verde",
                () -> calculateGreenPassport(companyId, selectedPeriod));

        // Conciliación bancaria: antes se devolvían cifras fijas (100 / 85 / 15) como
        // si fueran reales. Hasta que exista un servicio de conciliación con
        // movimientos importados, no se informa.
        ReconciliationStatsDTO reconciliationStats = null;
        warnings.add("Conciliación bancaria: sin datos de conciliación disponibles.");

        List<AnomalyWarning> acuseAlerts = java.util.Objects.requireNonNullElse(
                section(warnings, "Alertas de acuse de recibo", () -> acuseScheduler.getPendingAlerts(companyId)),
                List.of());
        // Los parámetros dependen del período consultado, no de un año fijo.
        TaxParameterEntity taxParams = section(warnings, "Parámetros tributarios",
                () -> taxRepo.findById("YEAR_" + selectedPeriod.getYear()).orElse(null));

        return ResponseEntity.ok(new ComplianceDashboardDTO(
                siiReport,
                f29Report,
                taxReport,
                anomalies,
                greenPassport,
                reconciliationStats,
                calculateHealthScore(siiReport, anomalies, greenPassport),
                acuseAlerts,
                taxParams,
                warnings));
    }

    /**
     * Ejecuta una sección del panel. Si falla, registra una advertencia en español y
     * devuelve null en vez de propagar el error.
     */
    private <T> T section(List<String> warnings, String name, java.util.concurrent.Callable<T> task) {
        try {
            return task.call();
        } catch (Exception e) {
            log.warn("Compliance: la sección '{}' no está disponible: {}", name, e.toString());
            warnings.add(name + ": no disponible" + reason(e));
            return null;
        }
    }

    private static String reason(Exception e) {
        String msg = e.getMessage() == null ? "" : e.getMessage();
        boolean siiTokenMissing = e instanceof com.casrusil.siierpai.shared.domain.exception.DomainException de
                && com.casrusil.siierpai.shared.domain.exception.ErrorCodes.SII_TOKEN_MISSING.equals(de.getErrorCode());
        if (siiTokenMissing || msg.toLowerCase().contains("token")) {
            return " (falta la conexión con el SII: token o certificado).";
        }
        return ".";
    }

    /**
     * 🆕 FERRARI ENGINE: Calcula el Green Passport.
     */
    private GreenPassportDTO calculateGreenPassport(CompanyId companyId, YearMonth period) {
        BigDecimal carbonFootprint = greenMetricsRepository.calculateTotalCarbonFootprint(companyId);
        BigDecimal greenScore = greenMetricsRepository.calculateTotalGreenScore(companyId);
        long greenSuppliers = greenMetricsRepository.countGreenSuppliers(companyId);

        // Calcular salud ambiental (0-100)
        BigDecimal environmentalHealth = greenScore.divide(new BigDecimal("10"), 2, java.math.RoundingMode.HALF_UP)
                .subtract(carbonFootprint.divide(new BigDecimal("1000"), 2, java.math.RoundingMode.HALF_UP))
                .add(new BigDecimal("50"));

        // Clamp entre 0 y 100
        if (environmentalHealth.compareTo(BigDecimal.ZERO) < 0) {
            environmentalHealth = BigDecimal.ZERO;
        }
        if (environmentalHealth.compareTo(new BigDecimal("100")) > 0) {
            environmentalHealth = new BigDecimal("100");
        }

        BalanceSheetReport balanceSheet = balanceSheetService.generateBalanceSheet(companyId, period.atEndOfMonth());

        // Salud financiera real y centralizada (misma fórmula que Sustainability).
        BigDecimal financialHealth = financialHealthService.calculateFromBalance(balanceSheet);

        String riskLevel = calculateRiskLevel(financialHealth, environmentalHealth);

        return new GreenPassportDTO(
                financialHealth,
                environmentalHealth,
                carbonFootprint,
                greenSuppliers,
                riskLevel);
    }

    private String calculateRiskLevel(BigDecimal financialHealth, BigDecimal environmentalHealth) {
        BigDecimal minHealth = financialHealth.min(environmentalHealth);
        if (minHealth.compareTo(new BigDecimal("70")) >= 0) {
            return "LOW";
        } else if (minHealth.compareTo(new BigDecimal("40")) >= 0) {
            return "MEDIUM";
        } else {
            return "HIGH";
        }
    }

    /**
     * 🆕 FERRARI ENGINE: Score global mejorado con sostenibilidad.
     */
    private int calculateHealthScore(SiiAuditReportDTO sii, List<AnomalyWarning> anomalies,
            GreenPassportDTO greenPassport) {
        int score = 100;

        // Penalización por desbalance SII (sin comparación disponible no se penaliza
        // ni se premia: el panel lo explica en warnings).
        if (sii != null && !sii.isMatch())
            score -= 20;

        // Penalización por anomalías
        long criticalAnomalies = anomalies.stream()
                .filter(a -> a.severity() == AnomalyWarning.Severity.CRITICAL)
                .count();
        score -= (int) (criticalAnomalies * 10);
        score -= (anomalies.size() * 3);

        // Bonificación por sostenibilidad
        if (greenPassport != null && greenPassport.environmentalHealth().compareTo(new BigDecimal("70")) >= 0) {
            score += 5;
        }

        return Math.max(0, Math.min(100, score));
    }
}