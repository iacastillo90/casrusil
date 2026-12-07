package com.casrusil.siierpai.modules.integration_sii.domain.service;

import com.casrusil.siierpai.modules.integration_sii.domain.exception.DteNotImplementedException;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteEmissionCommand;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteReference;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Valida una petición de emisión ANTES de reservar un folio: un folio
 * consumido no se recupera, así que todo lo que pueda fallar se revisa aquí.
 *
 * <p>
 * Reglas tomadas del XSD oficial {@code DTE_v10.xsd} (largos, enumeraciones,
 * máximo de líneas) y de los formatos del SII (DTE v2.5 y boletas v4.2):
 * Referencia obligatoria en notas de crédito/débito e IndTraslado obligatorio
 * en la guía de despacho.
 * </p>
 */
public final class DteEmissionCommandValidator {

    /** Detalle: maxOccurs del XSD de DTE. */
    static final int MAX_LINES_DTE = 60;
    /** Detalle: maxOccurs del XSD de boletas (EnvioBOLETA_v11.xsd). */
    static final int MAX_LINES_BOLETA = 1000;
    static final int MAX_REFERENCES = 40;

    private static final Set<InvoiceType> EMITTABLE = Set.of(
            InvoiceType.FACTURA_ELECTRONICA,
            InvoiceType.FACTURA_NO_AFECTA_O_EXENTA_ELECTRONICA,
            InvoiceType.BOLETA_ELECTRONICA,
            InvoiceType.BOLETA_EXENTA_ELECTRONICA,
            InvoiceType.GUIA_DESPACHO_ELECTRONICA,
            InvoiceType.NOTA_DEBITO_ELECTRONICA,
            InvoiceType.NOTA_CREDITO_ELECTRONICA);

    private DteEmissionCommandValidator() {
    }

    public static void validate(DteEmissionCommand command, LocalDate today) {
        if (command == null || command.type() == null) {
            throw new UnprocessableEntityException("Debes indicar el tipo de documento (tipoDte)");
        }
        InvoiceType type = command.type();
        if (type.isExport()) {
            throw new DteNotImplementedException("La emisión de documentos de exportación (110, 111, 112) "
                    + "no está implementada: requiere los datos de aduana (modalidad y cláusula de venta, "
                    + "vía de transporte, puertos, país, bultos) y moneda extranjera.");
        }
        if (!EMITTABLE.contains(type)) {
            throw new DteNotImplementedException("La emisión del tipo " + type.getCode() + " ("
                    + type.getDescription() + ") no está implementada.");
        }

        List<String> errors = new ArrayList<>();

        if (command.fechaEmision() != null && command.fechaEmision().isAfter(today)) {
            errors.add("la fecha de emisión no puede ser futura");
        }

        if (!type.isBoleta()) {
            if (!isValidRut(command.rutReceptor())) {
                errors.add("RUT del receptor inválido");
            }
            if (isBlank(command.razonSocialReceptor())) {
                errors.add("la razón social del receptor es obligatoria");
            } else if (command.razonSocialReceptor().trim().length() > 100) {
                errors.add("la razón social del receptor supera 100 caracteres");
            }
        } else if (!isBlank(command.rutReceptor()) && !isValidRut(command.rutReceptor())) {
            errors.add("RUT del receptor inválido");
        }

        validateLines(command, type, errors);
        validateReferences(command, type, errors);

        if (type == InvoiceType.GUIA_DESPACHO_ELECTRONICA) {
            if (command.indTraslado() == null || command.indTraslado() < 1 || command.indTraslado() > 9) {
                errors.add("la guía de despacho exige el indicador de traslado (indTraslado 1 a 9)");
            }
        } else if (command.indTraslado() != null) {
            errors.add("indTraslado solo aplica a la guía de despacho (52)");
        }
        if (command.tipoDespacho() != null) {
            if (command.tipoDespacho() < 1 || command.tipoDespacho() > 3) {
                errors.add("tipoDespacho debe ser 1, 2 o 3");
            }
            if (type.requiresReference() || type.isBoleta()) {
                errors.add("tipoDespacho no aplica a notas ni boletas");
            }
        }
        if (command.formaPago() != null && (command.formaPago() < 1 || command.formaPago() > 3)) {
            errors.add("formaPago debe ser 1 (contado), 2 (crédito) o 3 (sin costo)");
        }
        if (command.formaPago() != null && type.isBoleta()) {
            errors.add("formaPago no aplica a boletas");
        }

        if (errors.isEmpty() && !allowsZeroTotal(command, type)) {
            DteTotalsCalculator.Totals totals = DteTotalsCalculator.calculate(type, command.lines());
            if (totals.total().signum() <= 0) {
                errors.add("el monto total debe ser mayor que cero");
            }
        }

        if (!errors.isEmpty()) {
            throw new UnprocessableEntityException("No se puede emitir el documento: " + String.join("; ", errors));
        }
    }

    private static void validateLines(DteEmissionCommand command, InvoiceType type, List<String> errors) {
        List<DteEmissionCommand.Line> lines = command.lines();
        if (lines.isEmpty()) {
            errors.add("el documento debe tener al menos una línea de detalle");
            return;
        }
        int max = type.isBoleta() ? MAX_LINES_BOLETA : MAX_LINES_DTE;
        if (lines.size() > max) {
            errors.add("máximo " + max + " líneas de detalle por documento");
        }
        for (int i = 0; i < lines.size(); i++) {
            DteEmissionCommand.Line line = lines.get(i);
            String prefix = "línea " + (i + 1) + ": ";
            if (line == null) {
                errors.add(prefix + "vacía");
                continue;
            }
            if (isBlank(line.nombre())) {
                errors.add(prefix + "el nombre del ítem es obligatorio");
            } else if (line.nombre().trim().length() > 80) {
                errors.add(prefix + "el nombre del ítem supera 80 caracteres");
            }
            if (line.cantidad() == null || line.cantidad().signum() <= 0) {
                errors.add(prefix + "la cantidad debe ser mayor que cero");
            }
            if (line.precioUnitario() == null || line.precioUnitario().signum() < 0) {
                errors.add(prefix + "el precio no puede ser negativo");
            }
            if (line.codigo() != null && line.codigo().trim().length() > 35) {
                errors.add(prefix + "el código del ítem supera 35 caracteres");
            }
        }
    }

    private static void validateReferences(DteEmissionCommand command, InvoiceType type, List<String> errors) {
        List<DteReference> refs = command.referencias();
        if (type.requiresReference() && refs.isEmpty()) {
            errors.add("las notas de crédito y débito deben referenciar el documento que anulan o corrigen");
        }
        if (refs.size() > MAX_REFERENCES) {
            errors.add("máximo " + MAX_REFERENCES + " referencias por documento");
        }
        for (int i = 0; i < refs.size(); i++) {
            DteReference ref = refs.get(i);
            String prefix = "referencia " + (i + 1) + ": ";
            if (ref == null) {
                errors.add(prefix + "vacía");
                continue;
            }
            if (isBlank(ref.tpoDocRef()) || ref.tpoDocRef().trim().length() > 3) {
                errors.add(prefix + "tipo de documento referenciado inválido (1 a 3 caracteres)");
            }
            if (isBlank(ref.folioRef()) || ref.folioRef().trim().length() > 18) {
                errors.add(prefix + "folio referenciado inválido");
            }
            if (ref.fchRef() == null) {
                errors.add(prefix + "la fecha del documento referenciado es obligatoria");
            }
            if (ref.codRef() != null && (ref.codRef() < 1 || ref.codRef() > 3)) {
                errors.add(prefix + "codRef debe ser 1 (anula), 2 (corrige texto) o 3 (corrige montos)");
            }
            if (type.requiresReference() && ref.codRef() == null) {
                errors.add(prefix + "indica codRef: 1 anula, 2 corrige texto, 3 corrige montos");
            }
            if (ref.razonRef() != null && ref.razonRef().trim().length() > 90) {
                errors.add(prefix + "la razón supera 90 caracteres");
            }
        }
    }

    /**
     * Total cero permitido: guía que no constituye venta y nota que solo
     * corrige texto (CodRef 2).
     */
    private static boolean allowsZeroTotal(DteEmissionCommand command, InvoiceType type) {
        if (type == InvoiceType.GUIA_DESPACHO_ELECTRONICA) {
            return command.indTraslado() == null || command.indTraslado() != 1;
        }
        return type.requiresReference() && !command.referencias().isEmpty()
                && command.referencias().stream().allMatch(r -> r != null
                        && r.codRef() != null && r.codRef() == DteReference.COD_CORRIGE_TEXTO);
    }

    /** RUT chileno con dígito verificador (módulo 11). Acepta puntos. */
    public static boolean isValidRut(String rut) {
        if (isBlank(rut)) {
            return false;
        }
        String clean = rut.replace(".", "").replace(" ", "").toUpperCase(java.util.Locale.ROOT);
        if (!clean.matches("\\d{1,8}-[\\dK]")) {
            return false;
        }
        String[] parts = clean.split("-");
        long body = Long.parseLong(parts[0]);
        int sum = 0;
        int factor = 2;
        while (body > 0) {
            sum += (int) (body % 10) * factor;
            body /= 10;
            factor = factor == 7 ? 2 : factor + 1;
        }
        int dv = 11 - (sum % 11);
        char expected = dv == 11 ? '0' : dv == 10 ? 'K' : (char) ('0' + dv);
        return parts[1].charAt(0) == expected;
    }

    /** RUT sin puntos, con guion y DV en mayúscula (formato RUTType del XSD). */
    public static String normalizeRut(String rut) {
        return rut == null ? null : rut.replace(".", "").replace(" ", "").toUpperCase(java.util.Locale.ROOT);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    static BigDecimal zeroIfNull(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
