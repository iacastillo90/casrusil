package com.casrusil.siierpai.modules.integration_sii.domain.service;

import com.casrusil.siierpai.modules.integration_sii.domain.model.DteEmissionCommand;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteExtras;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceLine;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Arma el agregado {@link Invoice} (sin folio) y los {@link DteExtras} de una
 * petición de emisión, con los montos calculados en el servidor.
 */
public final class DteInvoiceFactory {

    static final String RUT_SIN_RECEPTOR = "66666666-6";

    private DteInvoiceFactory() {
    }

    public static Invoice buildInvoice(CompanyId companyId, String rutEmisor, String razonSocialEmisor,
            DteEmissionCommand command, DteTotalsCalculator.Totals totals, LocalDate today) {
        String rutReceptor = command.rutReceptor() == null || command.rutReceptor().isBlank()
                ? RUT_SIN_RECEPTOR
                : DteEmissionCommandValidator.normalizeRut(command.rutReceptor());

        List<InvoiceLine> lines = new ArrayList<>();
        for (int i = 0; i < command.lines().size(); i++) {
            DteEmissionCommand.Line line = command.lines().get(i);
            lines.add(new InvoiceLine(i + 1, line.nombre().trim(), trim(line.codigo()), line.cantidad(),
                    line.precioUnitario(), totals.lineAmounts().get(i), trim(line.unidad())));
        }

        Invoice invoice = Invoice.create(companyId, command.type(), null,
                DteEmissionCommandValidator.normalizeRut(rutEmisor), rutReceptor, razonSocialEmisor,
                command.fechaEmision() != null ? command.fechaEmision() : today,
                totals.neto(), totals.iva(), totals.total(), BigDecimal.ZERO, BigDecimal.ZERO,
                Invoice.ORIGIN_DTE_EMISSION, TransactionType.SALE, lines);
        String receptor = trim(command.razonSocialReceptor());
        return receptor != null ? invoice.withReceiverName(receptor) : invoice;
    }

    public static DteExtras buildExtras(DteEmissionCommand command, DteTotalsCalculator.Totals totals) {
        return new DteExtras(trim(command.giroReceptor()), trim(command.direccionReceptor()),
                trim(command.comunaReceptor()), command.referencias(), command.indTraslado(),
                command.tipoDespacho(), command.formaPago(), totals.lineExempt(), totals.exento());
    }

    private static String trim(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
