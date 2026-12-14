package com.casrusil.siierpai.modules.financial_shield.application.service;

import com.casrusil.siierpai.modules.financial_shield.domain.model.CashFlowHealth;
import com.casrusil.siierpai.modules.financial_shield.domain.model.FinancialOffer;
import com.casrusil.siierpai.modules.financial_shield.domain.model.GreenScore;
import com.casrusil.siierpai.modules.financial_shield.domain.model.RiskFactor;
import com.casrusil.siierpai.modules.financial_shield.domain.service.GreenCreditScoringService;
import com.casrusil.siierpai.modules.treasury.domain.port.in.TreasuryAiPredictorUseCase;
import com.casrusil.siierpai.modules.treasury.domain.port.in.TreasuryAiPredictorUseCase.AiForecastReport;
import com.casrusil.siierpai.modules.treasury.domain.port.in.TreasuryAiPredictorUseCase.ForecastPoint;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.util.ClpFormat;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Escudo Financiero del panel.
 *
 * <p>B30 (auditoría v6): mostraba "Saldo proyectado a 30 días $0 · Saludable" porque
 * leía {@code CashFlowProjectionService.projectCashFlow}, que devolvía siempre una
 * proyección vacía (saldo mínimo 0). Ahora usa la proyección real de la tesorería
 * ({@link TreasuryAiPredictorUseCase}) a {@value #DAYS} días para la empresa de la sesión,
 * así que el saldo coincide con el "proyectado" de {@code /treasury}.</p>
 *
 * <ul>
 * <li><b>Crítico</b>: el saldo al día 30 queda negativo.</li>
 * <li><b>En observación</b>: termina positivo pero algún día queda negativo, o hay
 * documentos vencidos.</li>
 * <li><b>Saludable</b>: nunca negativo y sin vencidos.</li>
 * <li><b>Sin datos suficientes</b>: no hay movimientos de caja o banco ni documentos abiertos.</li>
 * </ul>
 *
 * <p>Las ofertas no prometen tasas ni ahorros: no hay convenio con ninguna entidad.</p>
 */
@Service
public class FinancialShieldService {

    static final int DAYS = 30;
    private static final BigDecimal SURPLUS_THRESHOLD = new BigDecimal("5000000");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");

    private final TreasuryAiPredictorUseCase treasuryForecast;
    private final GreenCreditScoringService greenCreditScoringService;

    public FinancialShieldService(TreasuryAiPredictorUseCase treasuryForecast,
            GreenCreditScoringService greenCreditScoringService) {
        this.treasuryForecast = treasuryForecast;
        this.greenCreditScoringService = greenCreditScoringService;
    }

    public CashFlowHealth analyzeHealth(CompanyId companyId) {
        AiForecastReport forecast = treasuryForecast.predictCashFlow(companyId, DAYS);
        GreenScore greenScore = greenCreditScoringService.calculateScore(companyId);

        if (!forecast.dataAvailable()) {
            return new CashFlowHealth(CashFlowHealth.HealthStatus.INSUFFICIENT_DATA, null, null, List.of(),
                    greenScore, List.of(), null, null, false,
                    "Sin datos suficientes para proyectar la caja: " + forecast.message(), forecast.source());
        }

        BigDecimal current = forecast.currentLiquidity();
        BigDecimal projected = forecast.predictedLiquidity();
        BigDecimal minimum = current;
        LocalDate firstNegative = null;
        for (ForecastPoint point : forecast.dailyForecast()) {
            BigDecimal balance = point.estimatedAmount();
            if (balance.compareTo(minimum) < 0) {
                minimum = balance;
            }
            if (firstNegative == null && balance.signum() < 0) {
                firstNegative = LocalDate.parse(point.date());
            }
        }

        List<RiskFactor> risks = new ArrayList<>();
        if (projected.signum() < 0) {
            risks.add(new RiskFactor("El saldo de caja y banco queda en " + ClpFormat.format(projected)
                    + " al cabo de " + DAYS + " días.", RiskFactor.Severity.CRITICAL));
        }
        if (firstNegative != null) {
            risks.add(new RiskFactor("El saldo proyectado queda negativo el " + firstNegative.format(DATE)
                    + " (mínimo " + ClpFormat.format(minimum) + ") si los cobros y pagos ocurren en su vencimiento.",
                    RiskFactor.Severity.HIGH));
        }
        if (forecast.overdueReceivables().signum() > 0) {
            risks.add(new RiskFactor("Hay cobros vencidos por " + ClpFormat.format(forecast.overdueReceivables())
                    + ".", RiskFactor.Severity.MEDIUM));
        }
        if (forecast.overduePayables().signum() > 0) {
            risks.add(new RiskFactor("Hay pagos vencidos por " + ClpFormat.format(forecast.overduePayables())
                    + ".", RiskFactor.Severity.MEDIUM));
        }

        CashFlowHealth.HealthStatus status;
        if (projected.signum() < 0) {
            status = CashFlowHealth.HealthStatus.CRITICAL;
        } else if (firstNegative != null || forecast.overdueReceivables().signum() > 0
                || forecast.overduePayables().signum() > 0) {
            status = CashFlowHealth.HealthStatus.WARNING;
        } else {
            status = CashFlowHealth.HealthStatus.HEALTHY;
        }

        List<FinancialOffer> offers = new ArrayList<>();
        if (minimum.signum() < 0) {
            BigDecimal deficit = minimum.negate();
            if (greenScore.isEligibleForGreenCredit()) {
                offers.add(new FinancialOffer(
                        "Crédito verde",
                        "Tu pasaporte verde podría darte acceso a financiamiento con condiciones preferentes.",
                        deficit,
                        "Condiciones sujetas a la evaluación de la entidad financiera.",
                        "ACTION_APPLY_GREEN"));
            } else {
                offers.add(new FinancialOffer(
                        "Factoring",
                        "Adelanta el cobro de tus facturas para cubrir el déficit proyectado de "
                                + ClpFormat.format(deficit) + ".",
                        deficit,
                        "Condiciones sujetas a la evaluación de la entidad financiera.",
                        "ACTION_FACTORING"));
            }
        } else if (minimum.compareTo(SURPLUS_THRESHOLD) > 0) {
            offers.add(new FinancialOffer(
                    "Excedente de caja",
                    "Tu saldo mínimo proyectado supera " + ClpFormat.format(SURPLUS_THRESHOLD)
                            + ": podrías invertir parte del excedente.",
                    minimum.multiply(new BigDecimal("0.5")),
                    "Rentabilidad según el instrumento que elijas.",
                    "ACTION_INVEST"));
        }

        return new CashFlowHealth(status, projected, firstNegative, risks, greenScore, offers, current, minimum,
                true,
                "Saldo de Caja y Banco proyectado a " + DAYS + " días, igual que en Tesorería. "
                        + forecast.message(),
                forecast.source());
    }
}
