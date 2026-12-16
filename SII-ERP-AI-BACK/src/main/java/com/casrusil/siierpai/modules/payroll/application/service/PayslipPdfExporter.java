package com.casrusil.siierpai.modules.payroll.application.service;

import com.casrusil.siierpai.modules.payroll.domain.model.Employee;
import com.casrusil.siierpai.modules.payroll.domain.model.PayrollPeriod;
import com.casrusil.siierpai.modules.payroll.domain.model.Payslip;
import com.lowagie.text.Document;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.Locale;

/** Liquidación de sueldo en PDF, con haberes, descuentos legales y líquido a pagar. */
@Service
public class PayslipPdfExporter {

    public byte[] export(Payslip payslip, Employee employee, PayrollPeriod period) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document();
            PdfWriter.getInstance(document, out);
            document.open();

            Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18);
            Font sectionFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12);
            Paragraph title = new Paragraph("Liquidación de Sueldo", titleFont);
            title.setAlignment(Paragraph.ALIGN_CENTER);
            document.add(title);

            document.add(new Paragraph(" "));
            document.add(new Paragraph("Período: " + (period != null ? period.getPeriod() : payslip.getPeriodId())));
            if (employee != null) {
                document.add(new Paragraph("Trabajador: " + employee.getFullName()));
                document.add(new Paragraph("RUT: " + employee.getRut()));
                document.add(new Paragraph("AFP: " + employee.getAfp() + " · Salud: " + employee.getHealthSystem()));
            }

            document.add(new Paragraph(" "));
            document.add(new Paragraph("Haberes", sectionFont));
            line(document, "Sueldo base", payslip.getBaseSalary());
            line(document, "Gratificación (art. 50)", payslip.getGratification());
            line(document, "Total imponible", payslip.getTaxableIncome());
            line(document, "Asignaciones no imponibles", payslip.getNonTaxableIncome());

            document.add(new Paragraph(" "));
            document.add(new Paragraph("Descuentos legales", sectionFont));
            line(document, "AFP", payslip.getAfpDiscount());
            line(document, "Salud", payslip.getHealthDiscount());
            line(document, "Seguro de cesantía", payslip.getUnemploymentInsurance());
            line(document, "Impuesto único", payslip.getSingleTax());
            line(document, "Total descuentos", payslip.getTotalDiscounts());

            document.add(new Paragraph(" "));
            Font totalFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 14);
            document.add(new Paragraph("Líquido a pagar: " + money(payslip.getNetSalary()), totalFont));

            document.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo generar el PDF de la liquidación", e);
        }
    }

    private static void line(Document document, String label, BigDecimal amount) throws Exception {
        document.add(new Paragraph(label + ": " + money(amount)));
    }

    private static String money(BigDecimal amount) {
        NumberFormat format = NumberFormat.getIntegerInstance(Locale.forLanguageTag("es-CL"));
        return "$" + format.format(amount != null ? amount : BigDecimal.ZERO);
    }
}
