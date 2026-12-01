package com.casrusil.siierpai.modules.payroll.infrastructure.previred;

import com.casrusil.siierpai.modules.payroll.domain.model.Employee;
import com.casrusil.siierpai.modules.payroll.domain.model.PayrollPeriod;
import com.casrusil.siierpai.modules.payroll.domain.model.Payslip;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;

/**
 * Archivo de PreviRed en "Formato de Envío Estándar de Largo Variable, por separador":
 * 105 campos por línea separados por punto y coma.
 *
 * <p>Fuente: PreviRed, "Formato de Envío Estándar de Largo Variable", versión 101,
 * noviembre 2026 (https://www.previred.com/documents/FormatosArchivos/FormatoLargoVariablePorSeparador.pdf).
 * Las posiciones de cada campo siguen esa especificación; reemplaza el layout anterior,
 * que no coincidía con ella (p. ej. salud iba en el campo 30, que es la cuenta 2 de la AFP).</p>
 *
 * <p>Reglas del formato aplicadas: ningún campo se omite; numérico sin dato = 0 y
 * alfanumérico sin dato = vacío; montos enteros en pesos; sin blancos junto a los
 * separadores; fin de línea CRLF. El juego de caracteres no lo fija la especificación
 * y sigue configurable ({@code payroll.previred.charset}, decisión pendiente del dueño).</p>
 *
 * <p>❔ Campo 28: se informa la cotización AFP del trabajador más el 0,1 % del empleador a
 * la cuenta individual (Previred nov-2026 publica la tasa total, p. ej. Capital 11,54 %).
 * ❔ Campos 64/70 (Fonasa): se usa la renta imponible con tope AFP; la especificación
 * menciona un tope de 60 UF para el campo 64. ❔ Mutual (96–99) y CCAF (83–91) no están
 * modelados: se informan "sin mutual" / "sin CCAF". Confirmar todo con el validador de
 * PreviRed antes del primer envío real.</p>
 */
@Component
public class PreviredFileGenerator {

    private static final DateTimeFormatter PERIOD_FMT = DateTimeFormatter.ofPattern("MMyyyy");
    static final int FIELD_COUNT = 105;
    private static final String SEP = ";";

    /** Campos alfanuméricos de la especificación (van vacíos si no hay dato). */
    private static final java.util.Set<Integer> ALPHA = java.util.Set.of(
            2, 3, 4, 5, 6, 11, 14, 16, 17, 18, 25, 35, 36, 37, 41, 46, 51, 52, 53, 54,
            56, 57, 76, 104, 105);

    /**
     * Genera la línea principal (tipo 00) de un trabajador.
     */
    public String generateLine(Employee employee, Payslip payslip, PayrollPeriod period) {
        String[] f = new String[FIELD_COUNT];
        for (int i = 1; i <= FIELD_COUNT; i++) {
            f[i - 1] = ALPHA.contains(i) ? "" : "0";
        }

        String[] rutParts = splitRut(employee.getRut());
        String[] names = splitName(employee.getFullName());
        String periodStr = period.getPeriod().format(PERIOD_FMT);
        String afpCode = afpCode(employee.getAfp());
        boolean hasAfp = !"00".equals(afpCode);
        boolean fonasa = employee.getHealthSystem() == null
                || employee.getHealthSystem().toUpperCase(java.util.Locale.ROOT).contains("FONASA");
        int days = payslip.getWorkedDays() == null ? 30 : payslip.getWorkedDays();

        // 1-14 Identificación y período
        set(f, 1, rutParts[0]);
        set(f, 2, rutParts[1]);
        set(f, 3, names[0]);
        set(f, 4, names[1]);
        set(f, 5, names[2]);
        set(f, 6, employee.getGender() == null ? "" : employee.getGender().toUpperCase(java.util.Locale.ROOT));
        set(f, 7, "0");                                   // Nacionalidad: 0 chileno (sin dato en el modelo)
        set(f, 8, "01");                                  // Tipo de pago: remuneraciones del mes
        set(f, 9, periodStr);                             // Período desde
        set(f, 11, hasAfp ? "AFP" : "SIP");               // Régimen previsional
        set(f, 12, "0");                                  // Tipo de trabajador: activo
        set(f, 13, String.valueOf(days));                 // Días trabajados
        set(f, 14, "00");                                 // Línea principal
        // 15-25 Movimiento de personal y asignación familiar
        set(f, 18, payslip.getFamilyAllowanceBracket() == null ? "D" : payslip.getFamilyAllowanceBracket());
        set(f, 19, String.valueOf(employee.getFamilyLoads() == null ? 0 : employee.getFamilyLoads()));
        set(f, 22, intPeso(payslip.getFamilyAllowance()));
        set(f, 25, "N");
        // 26-29 AFP y SIS
        set(f, 26, afpCode);
        if (hasAfp) {
            set(f, 27, intPeso(payslip.getAfpTaxableBase()));
            set(f, 28, intPeso(sum(payslip.getAfpDiscount(), payslip.getEmployerAfpIndividual())));
            set(f, 29, intPeso(payslip.getEmployerSis()));
        }
        // 62-74 IPS / Fonasa
        if (fonasa) {
            set(f, 64, intPeso(payslip.getAfpTaxableBase()));
            set(f, 70, intPeso(payslip.getHealthDiscount()));
        }
        // 75-82 Salud
        set(f, 75, healthCode(employee.getHealthSystem()));
        if (!fonasa) {
            set(f, 77, intPeso(payslip.getAfpTaxableBase()));
            set(f, 78, "1");                              // Plan informado en pesos
            set(f, 79, intPeso(payslip.getHealthDiscount()));
            set(f, 80, intPeso(payslip.getHealthLegalDiscount()));
            set(f, 81, intPeso(nz(payslip.getHealthDiscount()).subtract(nz(payslip.getHealthLegalDiscount())).max(BigDecimal.ZERO)));
        }
        // 93-95 Jornada y Seguro Social (Ley 21.735)
        set(f, 93, "1");                                  // Jornada completa
        if (hasAfp) {
            set(f, 94, intPeso(payslip.getEmployerLifeExpectancy()));
            set(f, 95, intPeso(payslip.getEmployerProtectedReturn()));
        }
        // 100-102 Seguro de cesantía
        set(f, 100, intPeso(payslip.getAfcTaxableBase()));
        set(f, 101, intPeso(payslip.getUnemploymentInsurance()));
        set(f, 102, intPeso(payslip.getEmployerAfc()));

        return String.join(SEP, f);
    }

    /** Código AFP de PreviRed (tabla 10). */
    static String afpCode(String afp) {
        String n = com.casrusil.siierpai.modules.integration_chile_data.domain.model.LegalParameterCode.normalizeAfp(afp);
        return switch (n) {
            case "CUPRUM" -> "03";
            case "HABITAT" -> "05";
            case "PROVIDA" -> "08";
            case "PLANVITAL" -> "29";
            case "CAPITAL" -> "33";
            case "MODELO" -> "34";
            case "UNO" -> "35";
            case "", "NINGUNA", "SINAFP" -> "00";
            default -> throw new com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException(
                    "AFP sin código PreviRed: " + afp);
        };
    }

    /** Código de institución de salud de PreviRed (tabla 16). */
    static String healthCode(String health) {
        String n = health == null ? "FONASA" : java.text.Normalizer.normalize(health, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toUpperCase(java.util.Locale.ROOT).replaceAll("[^A-Z]", "");
        if (n.contains("FONASA")) return "07";
        if (n.contains("BANMEDICA")) return "01";
        if (n.contains("CONSALUD")) return "02";
        if (n.contains("VIDATRES")) return "03";
        if (n.contains("COLMENA")) return "04";
        if (n.contains("CRUZBLANCA")) return "05";
        if (n.contains("MASVIDA")) return "10";
        if (n.contains("ISALUD")) return "11";
        if (n.contains("FUNDACION")) return "12";
        if (n.contains("CRUZDELNORTE")) return "25";
        if (n.contains("ESENCIAL")) return "28";
        throw new com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException(
                "Institución de salud sin código PreviRed: " + health);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static BigDecimal sum(BigDecimal a, BigDecimal b) {
        return nz(a).add(nz(b));
    }

    /** Asigna un valor a un campo usando numeración 1-based (como el layout de PreviRed). */
    private void set(String[] fields, int oneBasedIndex, String value) {
        fields[oneBasedIndex - 1] = (value == null) ? "" : value;
    }

    /** Convierte un monto a entero en pesos (sin decimales ni separadores). */
    private String intPeso(BigDecimal amount) {
        if (amount == null) {
            return "0";
        }
        return amount.setScale(0, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    /** Separa el RUT en número (sin puntos) y dígito verificador. */
    private String[] splitRut(String rut) {
        if (rut == null || rut.isBlank()) {
            return new String[] { "0", "0" };
        }
        String clean = rut.replace(".", "").trim();
        int dash = clean.lastIndexOf('-');
        if (dash > 0) {
            return new String[] { clean.substring(0, dash), clean.substring(dash + 1).toUpperCase() };
        }
        // Sin guion: el último carácter es el DV.
        return new String[] {
                clean.substring(0, clean.length() - 1),
                clean.substring(clean.length() - 1).toUpperCase()
        };
    }

    /**
     * Separa el nombre completo en apellido paterno, materno y nombres (best-effort).
     * El modelo actual solo guarda {@code fullName}; en producción conviene separar
     * los apellidos en campos propios del trabajador.
     */
    private String[] splitName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return new String[] { "", "", "" };
        }
        String[] parts = fullName.trim().split("\\s+");
        if (parts.length == 1) {
            return new String[] { parts[0], "", "" };
        }
        if (parts.length == 2) {
            return new String[] { parts[0], "", parts[1] };
        }
        // 3+ tokens: paterno, materno, resto = nombres.
        String paterno = parts[0];
        String materno = parts[1];
        String nombres = String.join(" ", java.util.Arrays.copyOfRange(parts, 2, parts.length));
        return new String[] { paterno, materno, nombres };
    }
}
