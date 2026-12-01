package com.casrusil.siierpai.modules.integration_sii.domain.service;

import com.casrusil.siierpai.modules.integration_sii.domain.model.DteEmissionCommand;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Calcula los montos de un DTE a partir de sus líneas, en pesos enteros.
 *
 * <ul>
 * <li>Facturas, notas y guías (33, 52, 56, 61): precio neto. MntNeto = suma de
 * líneas afectas; IVA = MntNeto × 19% redondeado; MntTotal = MntNeto + MntExe +
 * IVA.</li>
 * <li>Exentos (34, 41): todo es MntExe; sin IVA.</li>
 * <li>Boleta afecta (39): el formato de boletas v4.2 del SII indica que, sin
 * IndMntNeto, PrcItem y MontoItem son brutos (IVA incluido) y MntNeto es el
 * total afecto dividido por (1 + tasa). IVA = total afecto − MntNeto.</li>
 * </ul>
 *
 * <p>
 * Tasa de IVA: 19% (DL 825, art. 14), la misma que usa el resto del sistema.
 * </p>
 */
public final class DteTotalsCalculator {

    public static final BigDecimal IVA_RATE = new BigDecimal("0.19");
    public static final int IVA_PERCENT = 19;

    private DteTotalsCalculator() {
    }

    public record Totals(BigDecimal neto, BigDecimal exento, BigDecimal iva, BigDecimal total,
            List<BigDecimal> lineAmounts, List<Boolean> lineExempt) {
    }

    public static Totals calculate(InvoiceType type, List<DteEmissionCommand.Line> lines) {
        BigDecimal afecto = BigDecimal.ZERO;
        BigDecimal exento = BigDecimal.ZERO;
        List<BigDecimal> amounts = new ArrayList<>(lines.size());
        List<Boolean> exempt = new ArrayList<>(lines.size());

        for (DteEmissionCommand.Line line : lines) {
            BigDecimal amount = lineAmount(line);
            boolean lineExempt = type.isExento() || line.exento();
            amounts.add(amount);
            exempt.add(lineExempt);
            if (lineExempt) {
                exento = exento.add(amount);
            } else {
                afecto = afecto.add(amount);
            }
        }

        BigDecimal neto;
        BigDecimal iva;
        if (type == InvoiceType.BOLETA_ELECTRONICA) {
            neto = afecto.divide(BigDecimal.ONE.add(IVA_RATE), 0, RoundingMode.HALF_UP);
            iva = afecto.subtract(neto);
        } else {
            neto = afecto;
            iva = afecto.multiply(IVA_RATE).setScale(0, RoundingMode.HALF_UP);
        }
        BigDecimal total = neto.add(iva).add(exento);
        return new Totals(neto, exento, iva, total, List.copyOf(amounts), List.copyOf(exempt));
    }

    /** Cantidad × precio, redondeado a pesos. */
    public static BigDecimal lineAmount(DteEmissionCommand.Line line) {
        return line.cantidad().multiply(line.precioUnitario()).setScale(0, RoundingMode.HALF_UP);
    }
}
