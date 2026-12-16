package com.casrusil.siierpai.modules.payroll.infrastructure.config;

import com.casrusil.siierpai.modules.payroll.domain.service.PayrollParameters;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Parámetros legales de remuneraciones, configurables con {@code payroll.chile.*}.
 *
 * <p>Los valores por defecto son los informados por Previred para las remuneraciones desde
 * agosto de 2026 (tope AFP y salud 90 UF, tope cesantía 135,2 UF, SIS 1,79%, aporte del
 * empleador de la reforma de pensiones 0,1% + 0,9% + 0,71% sin contar el SIS, tasas de AFP de
 * diciembre 2026). Cuando la Superintendencia de Pensiones o Previred publiquen nuevos valores,
 * basta con cambiar las propiedades; no hay que tocar código.
 *
 * <p>La mutual (Ley 16.744) usa por defecto 0,93% (0,90% básica + 0,03% Ley Sanna); si la
 * empresa tiene cotización adicional diferenciada, se configura en {@code mutual-rate}.
 */
@Component
@ConfigurationProperties(prefix = "payroll.chile")
public class PayrollParametersProvider {

    private BigDecimal pensionCapUf = new BigDecimal("90");
    private BigDecimal unemploymentCapUf = new BigDecimal("135.2");
    private BigDecimal sisRate = new BigDecimal("0.0179");
    private BigDecimal employerPensionRate = new BigDecimal("0.0171");
    private BigDecimal mutualRate = new BigDecimal("0.0093");
    private BigDecimal healthRate = new BigDecimal("0.07");
    private BigDecimal gratificationRate = new BigDecimal("0.25");
    private BigDecimal gratificationCapImm = new BigDecimal("4.75");
    /** Si la AFP del trabajador no está en la tabla se usa la más alta, para no descontar de menos. */
    private BigDecimal defaultAfpRate = new BigDecimal("0.1145");
    private Map<String, BigDecimal> afpRates = new LinkedHashMap<>(Map.of(
            "CAPITAL", new BigDecimal("0.1144"),
            "CUPRUM", new BigDecimal("0.1144"),
            "HABITAT", new BigDecimal("0.1127"),
            "PLANVITAL", new BigDecimal("0.1116"),
            "PROVIDA", new BigDecimal("0.1145"),
            "MODELO", new BigDecimal("0.1058"),
            "UNO", new BigDecimal("0.1046")));

    public PayrollParameters current() {
        Map<String, BigDecimal> normalized = new LinkedHashMap<>();
        afpRates.forEach((name, rate) -> normalized.put(PayrollParameters.normalizeAfp(name), rate));
        return new PayrollParameters(pensionCapUf, unemploymentCapUf, Map.copyOf(normalized), defaultAfpRate,
                sisRate, employerPensionRate, mutualRate, healthRate, gratificationRate, gratificationCapImm);
    }

    public BigDecimal getPensionCapUf() { return pensionCapUf; }
    public void setPensionCapUf(BigDecimal v) { this.pensionCapUf = v; }
    public BigDecimal getUnemploymentCapUf() { return unemploymentCapUf; }
    public void setUnemploymentCapUf(BigDecimal v) { this.unemploymentCapUf = v; }
    public BigDecimal getSisRate() { return sisRate; }
    public void setSisRate(BigDecimal v) { this.sisRate = v; }
    public BigDecimal getEmployerPensionRate() { return employerPensionRate; }
    public void setEmployerPensionRate(BigDecimal v) { this.employerPensionRate = v; }
    public BigDecimal getMutualRate() { return mutualRate; }
    public void setMutualRate(BigDecimal v) { this.mutualRate = v; }
    public BigDecimal getHealthRate() { return healthRate; }
    public void setHealthRate(BigDecimal v) { this.healthRate = v; }
    public BigDecimal getGratificationRate() { return gratificationRate; }
    public void setGratificationRate(BigDecimal v) { this.gratificationRate = v; }
    public BigDecimal getGratificationCapImm() { return gratificationCapImm; }
    public void setGratificationCapImm(BigDecimal v) { this.gratificationCapImm = v; }
    public BigDecimal getDefaultAfpRate() { return defaultAfpRate; }
    public void setDefaultAfpRate(BigDecimal v) { this.defaultAfpRate = v; }
    public Map<String, BigDecimal> getAfpRates() { return afpRates; }
    public void setAfpRates(Map<String, BigDecimal> v) { this.afpRates = new LinkedHashMap<>(v); }
}
