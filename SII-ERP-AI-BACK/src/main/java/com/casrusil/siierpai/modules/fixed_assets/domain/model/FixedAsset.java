package com.casrusil.siierpai.modules.fixed_assets.domain.model;

import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Map;
import java.util.UUID;

/**
 * Activo fijo con depreciación lineal tributaria (art. 31 N°5 de la Ley sobre Impuesto a la Renta).
 *
 * <ul>
 * <li>Vida útil normal según la tabla del SII por tipo de bien; se puede indicar otra al registrar.</li>
 * <li>Depreciación acelerada: un tercio de la vida útil normal, en años enteros (mínimo 1 año).</li>
 * <li>Se deprecia hasta dejar un valor residual de $1, desde el mes siguiente a la compra.</li>
 * </ul>
 */
public class FixedAsset {

    public static final String METHOD_NORMAL = "NORMAL";
    public static final String METHOD_ACCELERATED = "ACELERADA";
    /**
     * Depreciación instantánea del régimen Pro Pyme (art. 14 D LIR): todo el valor, menos $1, en el
     * mes de la compra, para que quede en el mismo ejercicio.
     */
    public static final String METHOD_INSTANT = "INSTANTANEA";
    /** Valor residual tributario: el bien se deprecia hasta quedar en $1. */
    public static final BigDecimal RESIDUAL_VALUE = BigDecimal.ONE;

    /**
     * Vida útil normal en meses por tipo de bien, según la tabla de vidas útiles del SII. Un tipo que
     * no está aquí usa {@link #DEFAULT_USEFUL_LIFE_MONTHS} y conviene confirmarlo con el contador.
     */
    public static final Map<String, Integer> SII_USEFUL_LIFE_MONTHS = Map.of(
            "VEHICLE", 84, // vehículos motorizados livianos: 7 años
            "IT", 72, // equipos computacionales y periféricos: 6 años
            "FURNITURE", 84, // muebles y enseres: 7 años
            "MACHINERY", 180, // maquinarias y equipos en general: 15 años
            "INSTALLATIONS", 120, // instalaciones en general: 10 años
            "TOOLS", 96); // herramientas pesadas: 8 años
    public static final int DEFAULT_USEFUL_LIFE_MONTHS = 120;

    private final UUID id;
    private final CompanyId companyId;
    private final String name;
    private final String category;
    private final BigDecimal purchaseValue;
    private final LocalDate purchaseDate;
    private final int usefulLifeMonths;
    private final String depreciationMethod;
    private BigDecimal currentResidualValue;
    private YearMonth lastDepreciationPeriod;

    public FixedAsset(UUID id, CompanyId companyId, String name, String category, BigDecimal purchaseValue,
            LocalDate purchaseDate, int usefulLifeMonths, String depreciationMethod, BigDecimal currentResidualValue,
            YearMonth lastDepreciationPeriod) {
        this.id = id;
        this.companyId = companyId;
        this.name = name;
        this.category = category;
        this.purchaseValue = purchaseValue;
        this.purchaseDate = purchaseDate;
        this.usefulLifeMonths = usefulLifeMonths;
        this.depreciationMethod = depreciationMethod != null ? depreciationMethod : METHOD_NORMAL;
        this.currentResidualValue = currentResidualValue != null ? currentResidualValue : purchaseValue;
        this.lastDepreciationPeriod = lastDepreciationPeriod;
    }

    public static int defaultUsefulLife(String category) {
        return SII_USEFUL_LIFE_MONTHS.getOrDefault(category, DEFAULT_USEFUL_LIFE_MONTHS);
    }

    /** Meses en que se deprecia: la vida normal o, en la acelerada, un tercio en años enteros. */
    public int getEffectiveLifeMonths() {
        if (METHOD_INSTANT.equals(depreciationMethod)) {
            return 1;
        }
        if (!METHOD_ACCELERATED.equals(depreciationMethod)) {
            return usefulLifeMonths;
        }
        int years = Math.max(1, (usefulLifeMonths / 12) / 3);
        return years * 12;
    }

    /** Cuota mensual en pesos: (valor de compra - $1) / meses de vida, redondeada al peso. */
    public BigDecimal getMonthlyDepreciation() {
        return purchaseValue.subtract(RESIDUAL_VALUE)
                .divide(BigDecimal.valueOf(getEffectiveLifeMonths()), 0, RoundingMode.HALF_UP);
    }

    public BigDecimal getAccumulatedDepreciation() {
        return purchaseValue.subtract(currentResidualValue);
    }

    /** Primer mes que se deprecia: el siguiente a la compra, salvo la instantánea, que es el mismo mes. */
    public YearMonth firstDepreciationPeriod() {
        if (METHOD_INSTANT.equals(depreciationMethod)) {
            return YearMonth.from(purchaseDate);
        }
        return YearMonth.from(purchaseDate).plusMonths(1);
    }

    /**
     * Deprecia hasta el período indicado, incluidos los meses que hayan quedado sin depreciar, y
     * devuelve el monto. Un mes ya depreciado, o un activo que ya llegó a $1, devuelve cero.
     */
    public BigDecimal depreciateThrough(YearMonth period) {
        YearMonth from = lastDepreciationPeriod == null ? firstDepreciationPeriod() : lastDepreciationPeriod.plusMonths(1);
        if (from.isAfter(period)) {
            return BigDecimal.ZERO;
        }
        long months = from.until(period, java.time.temporal.ChronoUnit.MONTHS) + 1;
        BigDecimal pending = currentResidualValue.subtract(RESIDUAL_VALUE).max(BigDecimal.ZERO);
        BigDecimal amount = getMonthlyDepreciation().multiply(BigDecimal.valueOf(months)).min(pending);
        currentResidualValue = currentResidualValue.subtract(amount);
        lastDepreciationPeriod = period;
        return amount;
    }

    public boolean isFullyDepreciated() {
        return currentResidualValue.compareTo(RESIDUAL_VALUE) <= 0;
    }

    public UUID getId() { return id; }
    public CompanyId getCompanyId() { return companyId; }
    public String getName() { return name; }
    public String getCategory() { return category; }
    public BigDecimal getPurchaseValue() { return purchaseValue; }
    public LocalDate getPurchaseDate() { return purchaseDate; }
    public int getUsefulLifeMonths() { return usefulLifeMonths; }
    public String getDepreciationMethod() { return depreciationMethod; }
    public BigDecimal getCurrentResidualValue() { return currentResidualValue; }
    public String getLastDepreciationPeriod() {
        return lastDepreciationPeriod != null ? lastDepreciationPeriod.toString() : null;
    }
    public YearMonth lastDepreciationYearMonth() { return lastDepreciationPeriod; }
}
