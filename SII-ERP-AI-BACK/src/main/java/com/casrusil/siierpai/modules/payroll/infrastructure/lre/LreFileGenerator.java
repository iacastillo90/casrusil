package com.casrusil.siierpai.modules.payroll.infrastructure.lre;

import com.casrusil.siierpai.modules.integration_chile_data.domain.model.LegalParameterCode;
import com.casrusil.siierpai.modules.payroll.domain.model.Employee;
import com.casrusil.siierpai.modules.payroll.domain.model.Payslip;
import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Libro de Remuneraciones Electrónico (LRE) de la Dirección del Trabajo.
 *
 * <p>Fuentes: "Manual de usuarias y usuarios LRE", versión 8.0 de marzo 2023
 * (https://static-content.api.dirtrab.cl/dt-docs/lre/lre_instrucciones_de_carga.pdf),
 * y "Suplemento Manual LRE", enero 2022
 * (https://static-content.api.dirtrab.cl/dt-docs/lre/lre_suplemento.pdf).</p>
 *
 * <p>Reglas del manual que se aplican: archivo CSV delimitado por punto y coma, con
 * fila de encabezados, codificación ANSI, una fila por trabajador, montos enteros
 * positivos, fechas dd/mm/aaaa, RUT sin puntos y con guion, campos opcionales sin
 * dato van vacíos, y no se agregan ni quitan columnas.</p>
 *
 * <p>❔ El texto exacto de cada encabezado no está en el manual (recomienda usar la
 * plantilla descargable de Mi DT). Se usa "glosa(código)"; confirmar con la plantilla
 * antes de producción. ❔ El manual 8.0 no trae códigos para los aportes del empleador
 * de la Ley 21.735 (cuenta individual, Seguro Social); no se informan hasta que la DT
 * publique los códigos.</p>
 */
@Component
public class LreFileGenerator {

    private static final String SEP = ";";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /** Columnas del LRE en el orden del anexo del manual (código → glosa). */
    static final Map<Integer, String> COLUMNS = new LinkedHashMap<>();

    static {
        col(1101, "Rut trabajador"); col(1102, "Fecha inicio contrato"); col(1103, "Fecha término de contrato");
        col(1104, "Causal término de contrato"); col(1105, "Región prestación de servicios");
        col(1106, "Comuna prestación de servicios"); col(1170, "Tipo impuesto a la renta");
        col(1146, "Técnico extranjero exención cot. previsionales"); col(1107, "Código tipo de jornada");
        col(1108, "Persona con discapacidad - pensionado por invalidez"); col(1109, "Pensionado por vejez");
        col(1141, "AFP"); col(1142, "IPS (ExINP)"); col(1143, "FONASA - ISAPRE"); col(1151, "AFC");
        col(1110, "CCAF"); col(1152, "Org. administrador ley 16.744"); col(1111, "Nro cargas familiares legales autorizadas");
        col(1112, "Nro de cargas familiares maternales"); col(1113, "Nro de cargas familiares invalidez");
        col(1114, "Tramo asignación familiar");
        for (int i = 1; i <= 10; i++) {
            col(1170 + i, "Rut org sindical " + i);
        }
        col(1115, "Nro días trabajados en el mes"); col(1116, "Nro días de licencia médica en el mes");
        col(1117, "Nro días de vacaciones en el mes"); col(1118, "Subsidio trabajador joven");
        col(1154, "Puesto Trabajo Pesado"); col(1155, "APVI"); col(1157, "APVC");
        col(1131, "Indemnización a todo evento"); col(1132, "Tasa indemnización a todo evento");
        // Haberes imponibles y tributables
        col(2101, "Sueldo"); col(2102, "Sobresueldo"); col(2103, "Comisiones (mensual)"); col(2104, "Semana corrida mensual");
        col(2105, "Participación (mensual)"); col(2106, "Gratificación (mensual)"); col(2107, "Recargo 30% día domingo");
        col(2108, "Remun. variable pagada en vacaciones"); col(2109, "Remun. variable pagada en clausura");
        col(2110, "Aguinaldo"); col(2111, "Bonos u otras remun. fijas mensuales"); col(2112, "Tratos (mensual)");
        col(2113, "Bonos u otras remun. variables mensuales o superiores a un mes"); col(2114, "Ejercicio opción no pactada");
        col(2115, "Beneficios en especie constitutivos de remun"); col(2116, "Remuneraciones bimestrales");
        col(2117, "Remuneraciones trimestrales"); col(2118, "Remuneraciones cuatrimestral"); col(2119, "Remuneraciones semestrales");
        col(2120, "Remuneraciones anuales"); col(2121, "Participación anual"); col(2122, "Gratificación anual");
        col(2123, "Otras remuneraciones superiores a un mes"); col(2124, "Pago por horas de trabajo sindical");
        col(2161, "Sueldo empresarial");
        // Haberes imponibles y no tributables
        col(2201, "Subsidio por incapacidad laboral por licencia médica"); col(2202, "Beca de estudio");
        col(2203, "Gratificaciones de zona"); col(2204, "Otros ingresos no constitutivos de renta");
        // Haberes no imponibles y no tributables
        col(2301, "Colación"); col(2302, "Movilización"); col(2303, "Viáticos"); col(2304, "Asignación de pérdida de caja");
        col(2305, "Asignación de desgaste herramienta"); col(2311, "Asignación familiar legal");
        col(2306, "Gastos por causa del trabajo"); col(2307, "Gastos por cambio de residencia"); col(2308, "Sala cuna");
        col(2309, "Asignación trabajo a distancia o teletrabajo"); col(2347, "Depósito convenido hasta UF 900");
        col(2310, "Alojamiento por razones de trabajo"); col(2312, "Asignación de traslación");
        col(2313, "Indemnización por feriado legal"); col(2314, "Indemnización años de servicio");
        col(2315, "Indemnización sustitutiva del aviso previo"); col(2316, "Indemnización fuero maternal");
        col(2331, "Pago indemnización a todo evento");
        // Haberes no imponibles y tributables
        col(2417, "Indemnizaciones voluntarias tributables"); col(2418, "Indemnizaciones contractuales tributables");
        // Descuentos
        col(3141, "Cotización obligatoria previsional (AFP o IPS)"); col(3143, "Cotización obligatoria salud 7%");
        col(3144, "Cotización voluntaria para salud"); col(3151, "Cotización AFC - trabajador");
        col(3146, "Cotizaciones técnico extranjero para seguridad social fuera de Chile");
        col(3147, "Descuento depósito convenido hasta UF 900 anual"); col(3155, "Cotización APVi Mod A");
        col(3156, "Cotización APVi Mod B hasta UF50"); col(3157, "Cotización APVc Mod A");
        col(3158, "Cotización APVc Mod B hasta UF50"); col(3161, "Impuesto retenido por remuneraciones");
        col(3162, "Impuesto retenido por indemnizaciones"); col(3163, "Mayor retención de impuestos solicitada por el trabajador");
        col(3164, "Impuesto retenido por reliquidación remun. devengadas otros períodos");
        col(3165, "Diferencia impuesto reliquidación remun. devengadas en este período");
        col(3166, "Retención préstamo clase media 2020 (Ley 21.252)"); col(3167, "Rebaja zona extrema DL 889");
        for (int i = 1; i <= 10; i++) {
            col(3170 + i, "Cuota sindical " + i);
        }
        col(3110, "Crédito social CCAF"); col(3181, "Cuota vivienda o educación"); col(3182, "Crédito cooperativas de ahorro");
        col(3183, "Otros descuentos autorizados y solicitados por el trabajador");
        col(3154, "Cotización adicional trabajo pesado - trabajador"); col(3184, "Donaciones culturales y de reconstrucción");
        col(3185, "Otros descuentos"); col(3186, "Pensiones de alimentos"); col(3187, "Descuento mujer casada");
        col(3188, "Descuentos por anticipos y préstamos");
        // Aportes del empleador
        col(4151, "AFC - Aporte empleador"); col(4152, "Aporte empleador seguro accidentes del trabajo y Ley SANNA");
        col(4131, "Aporte empleador indemnización a todo evento"); col(4154, "Aporte adicional trabajo pesado - empleador");
        col(4155, "Aporte empleador seguro invalidez y sobrevivencia"); col(4157, "APVC - Aporte Empleador");
        // Totales
        col(5201, "Total haberes"); col(5210, "Total haberes imponibles y tributables");
        col(5220, "Total haberes imponibles no tributables"); col(5230, "Total haberes no imponibles y no tributables");
        col(5240, "Total haberes no imponibles y tributables"); col(5301, "Total descuentos");
        col(5361, "Total descuentos impuestos a las remuneraciones"); col(5362, "Total descuentos impuestos por indemnizaciones");
        col(5341, "Total descuentos por cotizaciones del trabajador"); col(5302, "Total otros descuentos");
        col(5410, "Total aportes empleador"); col(5501, "Total líquido"); col(5502, "Total indemnizaciones");
        col(5564, "Total indemnizaciones tributables"); col(5565, "Total indemnizaciones no tributables");
    }

    /** Códigos de identificación que se informan vacíos cuando no hay dato (opcionales). */
    private static final java.util.Set<Integer> TEXT_CODES = java.util.Set.of(
            1101, 1102, 1103, 1104, 1105, 1106, 1114, 1154, 1132,
            1171, 1172, 1173, 1174, 1175, 1176, 1177, 1178, 1179, 1180);

    private static void col(int code, String name) {
        COLUMNS.put(code, name);
    }

    public String header() {
        StringBuilder sb = new StringBuilder();
        COLUMNS.forEach((code, name) -> {
            if (!sb.isEmpty()) sb.append(SEP);
            sb.append(name).append('(').append(code).append(')');
        });
        return sb.toString();
    }

    /** Una fila del LRE para un trabajador con su liquidación del período. */
    public String row(Employee employee, Payslip p) {
        Map<Integer, String> v = new LinkedHashMap<>();
        COLUMNS.keySet().forEach(code -> v.put(code, TEXT_CODES.contains(code) ? "" : "0"));

        v.put(1101, rut(employee.getRut()));
        v.put(1102, employee.getHireDate() == null ? "" : employee.getHireDate().format(DATE));
        v.put(1170, "1");                      // Impuesto único de segunda categoría
        v.put(1107, "101");                    // ❔ jornada ordinaria art. 22 (confirmar tabla de jornadas)
        v.put(1141, afpCode(employee.getAfp()));
        v.put(1143, healthCode(employee.getHealthSystem()));
        v.put(1151, "1");                      // afiliado al seguro de cesantía (todo dependiente)
        v.put(1111, String.valueOf(employee.getFamilyLoads() == null ? 0 : employee.getFamilyLoads()));
        v.put(1114, p.getFamilyAllowanceBracket() == null ? "S" : p.getFamilyAllowanceBracket());
        v.put(1115, String.valueOf(p.getWorkedDays() == null ? 30 : p.getWorkedDays()));

        BigDecimal sueldo = nz(p.getBaseSalary());
        BigDecimal sobresueldo = nz(p.getOvertimePay());
        BigDecimal gratificacion = nz(p.getGratification());
        BigDecimal bonos = nz(p.getOtherTaxableIncome());
        v.put(2101, amt(sueldo));
        v.put(2102, amt(sobresueldo));                 // horas extraordinarias
        v.put(2106, amt(gratificacion));
        v.put(2113, amt(bonos));
        v.put(2301, amt(p.getMealAllowance()));
        v.put(2302, amt(p.getTransportAllowance()));
        v.put(2311, amt(p.getFamilyAllowance()));

        BigDecimal healthLegal = nz(p.getHealthLegalDiscount());
        BigDecimal healthVoluntary = nz(p.getHealthDiscount()).subtract(healthLegal).max(BigDecimal.ZERO);
        v.put(3141, amt(p.getAfpDiscount()));
        v.put(3143, amt(healthLegal));
        v.put(3144, amt(healthVoluntary));
        v.put(3151, amt(p.getUnemploymentInsurance()));
        v.put(3161, amt(p.getSingleTax()));

        v.put(4151, amt(p.getEmployerAfc()));
        v.put(4155, amt(p.getEmployerSis()));
        // 4152 (accidentes del trabajo, obligatorio) queda en 0: la tasa de la mutual
        // de cada empresa no está en el sistema. Ver informe.

        BigDecimal imponibles = sueldo.add(sobresueldo).add(gratificacion).add(bonos);
        BigDecimal noImponibles = nz(p.getNonTaxableIncome());
        BigDecimal cotizaciones = nz(p.getAfpDiscount()).add(nz(p.getHealthDiscount())).add(nz(p.getUnemploymentInsurance()));
        BigDecimal aportes = nz(p.getEmployerAfc()).add(nz(p.getEmployerSis()));
        v.put(5201, amt(imponibles.add(noImponibles)));
        v.put(5210, amt(imponibles));
        v.put(5230, amt(noImponibles));
        v.put(5301, amt(p.getTotalDiscounts()));
        v.put(5361, amt(p.getSingleTax()));
        v.put(5341, amt(cotizaciones));
        v.put(5410, amt(aportes));
        v.put(5501, amt(p.getNetSalary()));

        return String.join(SEP, v.values());
    }

    public String fileName(String companyRut, java.time.YearMonth period) {
        String rut = companyRut == null ? "" : companyRut.replace(".", "").trim();
        return rut + "_" + period.format(DateTimeFormatter.ofPattern("yyyyMM")) + ".csv";
    }

    /** Código AFP del LRE (campo 1141). */
    static String afpCode(String afp) {
        String n = LegalParameterCode.normalizeAfp(afp);
        return switch (n) {
            case "PROVIDA" -> "6";
            case "PLANVITAL" -> "11";
            case "CUPRUM" -> "13";
            case "HABITAT" -> "14";
            case "UNO" -> "19";
            case "CAPITAL" -> "31";
            case "MODELO" -> "103";
            case "", "NINGUNA", "SINAFP" -> "100";
            default -> throw new UnprocessableEntityException("AFP sin código LRE: " + afp);
        };
    }

    /** Código de salud del LRE (campo 1143). Isapres fuera de la tabla del manual → 422. */
    static String healthCode(String health) {
        String n = health == null ? "FONASA" : java.text.Normalizer.normalize(health, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toUpperCase(Locale.ROOT).replaceAll("[^A-Z]", "");
        if (n.contains("FONASA")) return "102";
        if (n.contains("CRUZBLANCA")) return "1";
        if (n.contains("BANMEDICA")) return "3";
        if (n.contains("COLMENA")) return "4";
        if (n.contains("CONSALUD")) return "9";
        if (n.contains("VIDATRES")) return "12";
        throw new UnprocessableEntityException("Institución de salud sin código LRE confirmado: " + health);
    }

    /** RUT sin puntos, con guion y sin cero inicial (formato del manual). */
    static String rut(String rut) {
        if (rut == null) return "";
        String clean = rut.replace(".", "").replace(" ", "").toUpperCase(Locale.ROOT);
        if (!clean.contains("-") && clean.length() > 1) {
            clean = clean.substring(0, clean.length() - 1) + "-" + clean.substring(clean.length() - 1);
        }
        return clean.replaceFirst("^0+", "");
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static String amt(BigDecimal v) {
        return nz(v).setScale(0, RoundingMode.HALF_UP).max(BigDecimal.ZERO).toPlainString();
    }

    List<Integer> codes() {
        return List.copyOf(COLUMNS.keySet());
    }
}
