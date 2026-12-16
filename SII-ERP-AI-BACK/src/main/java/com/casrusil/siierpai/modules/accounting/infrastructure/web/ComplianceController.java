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

import com.casrusil.siierpai.modules.compliance.application.service.AcuseReciboScheduler;
import com.casrusil.siierpai.modules.compliance.infrastructure.persistence.repository.TaxParameterJpaRepository;
import com.casrusil.siierpai.modules.compliance.infrastructure.persistence.entity.TaxParameterEntity;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.concurrent.StructuredTaskScope;

/**
 * 🧠 FERRARI ENGINE PHASE 4: Centro de Inteligencia Unificado.
 * 
 * <p>
 * NOTA: Este controlador ha sido refactorizado para removir dependencias del
 * banking module (banking module fue removido para evitar conflicto de entidades
 * con bankingsync module). Las estadísticas de conciliación ahora son mock
 * hasta que se implemente un nuevo servicio de conciliación.
 * 
 * @since 2.0 - Ferrari Engine Refactoring
 */
@RestController
@RequestMapping("/api/v1/compliance")
@Tag(name = "Compliance Center", description = "Centro de Inteligencia Financiera y Tributaria")
@PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT','AUDITOR')")
public class ComplianceController {

    private final SiiAuditorService siiAuditorService;
    private final AnomalyDetectionService anomalyDetectionService;
    private final F29CalculatorService f29CalculatorService;
    private final TaxAuditService taxAuditService;
    private final GreenMetricsRepository greenMetricsRepository;
    private final BalanceSheetService balanceSheetService;
    private final AcuseReciboScheduler acuseScheduler;
    private final TaxParameterJpaRepository taxRepo;
    private final com.casrusil.siierpai.modules.accounting.domain.service.FinancialHealthService financialHealthService;
    private final com.casrusil.siierpai.modules.bankingsync.domain.port.out.BankTransactionRepository bankTransactionRepository;

    public ComplianceController(
            SiiAuditorService siiAuditorService,
            AnomalyDetectionService anomalyDetectionService,
            F29CalculatorService f29CalculatorService,
            TaxAuditService taxAuditService,
            GreenMetricsRepository greenMetricsRepository,
            BalanceSheetService balanceSheetService,
            AcuseReciboScheduler acuseScheduler,
            TaxParameterJpaRepository taxRepo,
            com.casrusil.siierpai.modules.accounting.domain.service.FinancialHealthService financialHealthService,
            com.casrusil.siierpai.modules.bankingsync.domain.port.out.BankTransactionRepository bankTransactionRepository) {
        this.siiAuditorService = siiAuditorService;
        this.anomalyDetectionService = anomalyDetectionService;
        this.f29CalculatorService = f29CalculatorService;
        this.taxAuditService = taxAuditService;
        this.greenMetricsRepository = greenMetricsRepository;
        this.balanceSheetService = balanceSheetService;
        this.acuseScheduler = acuseScheduler;
        this.taxRepo = taxRepo;
        this.financialHealthService = financialHealthService;
        this.bankTransactionRepository = bankTransactionRepository;
    }

    @GetMapping("/dashboard")
    @PreAuthorize("hasRole('ADMIN') or hasRole('ACCOUNTANT')")
    @Operation(summary = "🧠 Obtiene el Dashboard Unificado Ferrari Engine")
    public ResponseEntity<ComplianceDashboardDTO> getComplianceDashboard(
            @RequestParam(value = "period", required = false) YearMonth period) {

        if (period == null)
            period = YearMonth.now();
        final YearMonth selectedPeriod = period;
        // La empresa sale del JWT (CompanyContext), nunca de un header del cliente.
        final CompanyId companyId = com.casrusil.siierpai.shared.infrastructure.context.CompanyContext.requireCompanyId();

        // Ejecución paralela con Virtual Threads (Java 21+)
        try (var scope = new StructuredTaskScope.ShutdownOnFailure()) {

            // Sin sesión con el SII (empresa nueva o sin certificado) el cruce no se puede hacer,
            // pero el resto del panel sí. Antes la falta de token tumbaba todo el panel con un 500.
            var siiTask = scope.fork(() -> {
                try {
                    return siiAuditorService.compareWithSii(
                            companyId, selectedPeriod.getMonthValue(), selectedPeriod.getYear());
                } catch (IllegalStateException noSiiSession) {
                    return null;
                }
            });

            var f29Task = scope.fork(() -> f29CalculatorService.calculateDraftF29(
                    companyId, selectedPeriod));

            var taxTask = scope.fork(() -> taxAuditService.performAudit(
                    companyId, selectedPeriod.getYear(),
                    selectedPeriod.getMonthValue(), java.util.Collections.emptyList()));

            scope.join();
            scope.throwIfFailed();

            SiiAuditReportDTO siiReport = (SiiAuditReportDTO) siiTask.get();
            DraftF29 draftF29 = (DraftF29) f29Task.get();
            F29Report f29Report = draftF29.report();
            TaxAuditReport taxReport = (TaxAuditReport) taxTask.get();

            // 🆕 FERRARI ENGINE: Detección completa de anomalías
            List<AnomalyWarning> anomalies = anomalyDetectionService.detectAllAnomalies(
                    companyId, selectedPeriod, f29Report);

            // 🆕 FERRARI ENGINE: Green Passport
            GreenPassportDTO greenPassport = calculateGreenPassport(companyId, selectedPeriod);

            ReconciliationStatsDTO reconciliationStats = reconciliationStats(companyId, selectedPeriod);

            List<AnomalyWarning> acuseAlerts = acuseScheduler.getPendingAlerts(companyId);
            TaxParameterEntity taxParams = taxRepo.findById("YEAR_" + selectedPeriod.getYear()).orElse(null);

            return ResponseEntity.ok(new ComplianceDashboardDTO(
                    siiReport,
                    f29Report,
                    taxReport,
                    anomalies,
                    greenPassport,
                    reconciliationStats,
                    calculateHealthScore(siiReport, anomalies, greenPassport),
                    acuseAlerts,
                    taxParams));
        } catch (Exception e) {
            throw new RuntimeException("Error generando Dashboard de Compliance", e);
        }
    }

    /**
     * 🆕 FERRARI ENGINE: Calcula el Green Passport.
     */
    private GreenPassportDTO calculateGreenPassport(CompanyId companyId, YearMonth period) {
        BigDecimal carbonFootprint = greenMetricsRepository.calculateTotalCarbonFootprint(companyId);
        BigDecimal greenScore = greenMetricsRepository.calculateTotalGreenScore(companyId);
        long greenSuppliers = greenMetricsRepository.countGreenSuppliers(companyId);

        // Calcular salud ambiental (0-100)
        BigDecimal environmentalHealth = greenScore.divide(new BigDecimal("10"), 2, BigDecimal.ROUND_HALF_UP)
                .subtract(carbonFootprint.divide(new BigDecimal("1000"), 2, BigDecimal.ROUND_HALF_UP))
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

        // Penalización por desbalance SII (sin cruce disponible no se penaliza)
        if (sii != null && !sii.isMatch())
            score -= 20;

        // Penalización por anomalías
        long criticalAnomalies = anomalies.stream()
                .filter(a -> a.severity() == AnomalyWarning.Severity.CRITICAL)
                .count();
        score -= (int) (criticalAnomalies * 10);
        score -= (anomalies.size() * 3);

        // Bonificación por sostenibilidad
        if (greenPassport.environmentalHealth().compareTo(new BigDecimal("70")) >= 0) {
            score += 5;
        }

        return Math.max(0, Math.min(100, score));
    }

    /**
     * Estadísticas de conciliación a partir de los movimientos bancarios reales
     * del período (antes eran valores fijos 100/85/15).
     */
    private ReconciliationStatsDTO reconciliationStats(CompanyId companyId, YearMonth period) {
        var txns = bankTransactionRepository.findByCompanyId(companyId).stream()
                .filter(t -> t.getTransactionDate() != null
                        && YearMonth.from(t.getTransactionDate()).equals(period))
                .filter(t -> !"IGNORED".equals(t.getStatus()))
                .toList();
        int total = txns.size();
        int reconciled = (int) txns.stream().filter(t -> "RECONCILED".equals(t.getStatus())).count();
        int pending = total - reconciled;
        double rate = total == 0 ? 0.0 : (double) reconciled / total;
        // No hay conciliación automática con puntaje de confianza: se informa 0.
        return new ReconciliationStatsDTO(total, reconciled, pending, rate, 0.0);
    }
}
