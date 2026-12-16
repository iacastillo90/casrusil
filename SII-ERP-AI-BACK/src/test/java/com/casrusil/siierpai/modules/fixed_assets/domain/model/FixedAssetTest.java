package com.casrusil.siierpai.modules.fixed_assets.domain.model;

import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Depreciación lineal según la vida útil del SII, con valor residual de $1. */
class FixedAssetTest {

    private static FixedAsset asset(String value, LocalDate purchase, int life, String method) {
        return new FixedAsset(UUID.randomUUID(), new CompanyId(UUID.randomUUID()), "Notebook", "IT",
                new BigDecimal(value), purchase, life, method, null, null);
    }

    @Test
    void laCuotaMensualDejaUnPesoDeValorResidual() {
        FixedAsset a = asset("721", LocalDate.of(2026, 1, 15), 72, FixedAsset.METHOD_NORMAL);
        assertThat(a.getMonthlyDepreciation()).isEqualByComparingTo("10");
        assertThat(a.getEffectiveLifeMonths()).isEqualTo(72);
    }

    @Test
    void laAceleradaUsaUnTercioDeLaVidaEnAniosEnteros() {
        FixedAsset it = asset("1000", LocalDate.of(2026, 1, 1), 72, FixedAsset.METHOD_ACCELERATED);
        assertThat(it.getEffectiveLifeMonths()).isEqualTo(24);
        FixedAsset corta = asset("1000", LocalDate.of(2026, 1, 1), 24, FixedAsset.METHOD_ACCELERATED);
        assertThat(corta.getEffectiveLifeMonths()).isEqualTo(12);
    }

    @Test
    void empiezaElMesSiguienteALaCompraYNoDepreciaElMesDeCompra() {
        FixedAsset a = asset("721", LocalDate.of(2026, 3, 31), 72, FixedAsset.METHOD_NORMAL);
        assertThat(a.firstDepreciationPeriod()).isEqualTo(YearMonth.of(2026, 4));
        assertThat(a.depreciateThrough(YearMonth.of(2026, 3))).isEqualByComparingTo("0");
        assertThat(a.getLastDepreciationPeriod()).isNull();
    }

    @Test
    void cubreLosMesesAtrasadosYNoRepiteUnMesYaDepreciado() {
        FixedAsset a = asset("721", LocalDate.of(2026, 1, 10), 72, FixedAsset.METHOD_NORMAL);
        // Febrero, marzo y abril: tres cuotas de $10.
        assertThat(a.depreciateThrough(YearMonth.of(2026, 4))).isEqualByComparingTo("30");
        assertThat(a.getLastDepreciationPeriod()).isEqualTo("2026-04");
        assertThat(a.depreciateThrough(YearMonth.of(2026, 4))).isEqualByComparingTo("0");
        assertThat(a.depreciateThrough(YearMonth.of(2026, 5))).isEqualByComparingTo("10");
        assertThat(a.getAccumulatedDepreciation()).isEqualByComparingTo("40");
        assertThat(a.getCurrentResidualValue()).isEqualByComparingTo("681");
    }

    @Test
    void nuncaBajaDeUnPeso() {
        FixedAsset a = asset("721", LocalDate.of(2010, 1, 1), 72, FixedAsset.METHOD_NORMAL);
        assertThat(a.depreciateThrough(YearMonth.of(2026, 1))).isEqualByComparingTo("720");
        assertThat(a.getCurrentResidualValue()).isEqualByComparingTo("1");
        assertThat(a.isFullyDepreciated()).isTrue();
        assertThat(a.depreciateThrough(YearMonth.of(2026, 2))).isEqualByComparingTo("0");
    }

    @Test
    void laInstantaneaDepreciaTodoMenosUnPesoEnElMesDeCompra() {
        FixedAsset a = asset("1500000", LocalDate.of(2026, 12, 20), 72, FixedAsset.METHOD_INSTANT);
        assertThat(a.getEffectiveLifeMonths()).isEqualTo(1);
        assertThat(a.firstDepreciationPeriod()).isEqualTo(YearMonth.of(2026, 12));
        assertThat(a.depreciateThrough(YearMonth.of(2026, 12))).isEqualByComparingTo("1499999");
        assertThat(a.getCurrentResidualValue()).isEqualByComparingTo("1");
        assertThat(a.depreciateThrough(YearMonth.of(2027, 1))).isEqualByComparingTo("0");
    }

    @Test
    void laVidaUtilPorDefectoSaleDeLaTablaDelSii() {
        assertThat(FixedAsset.defaultUsefulLife("VEHICLE")).isEqualTo(84);
        assertThat(FixedAsset.defaultUsefulLife("IT")).isEqualTo(72);
        assertThat(FixedAsset.defaultUsefulLife("OTRA")).isEqualTo(FixedAsset.DEFAULT_USEFUL_LIFE_MONTHS);
    }
}
