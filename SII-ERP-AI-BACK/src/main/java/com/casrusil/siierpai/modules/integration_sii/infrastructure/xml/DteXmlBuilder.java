package com.casrusil.siierpai.modules.integration_sii.infrastructure.xml;

import com.casrusil.siierpai.modules.integration_sii.domain.model.DteExtras;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteReference;
import com.casrusil.siierpai.modules.integration_sii.domain.service.DteTotalsCalculator;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceLine;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Constructor del XML de un Documento Tributario Electrónico.
 *
 * <p>
 * Dos formatos, según el tipo:
 * </p>
 * <ul>
 * <li><b>DTE</b> (33, 34, 52, 56, 61) — esquema {@code DTE_v10.xsd}: Emisor
 * con {@code RznSoc/GiroEmis/Acteco}; Totales con {@code TasaIVA};
 * {@code Referencia} con {@code FchRef}; {@code IndTraslado} en la guía.</li>
 * <li><b>Boleta</b> (39, 41) — esquema {@code EnvioBOLETA_v11.xsd} y formato
 * de boletas v4.2: {@code IndServicio} obligatorio, Emisor con
 * {@code RznSocEmisor/GiroEmisor}, sin {@code TasaIVA}, montos de línea
 * brutos y {@code Referencia} sin fecha.</li>
 * </ul>
 *
 * <p>
 * El orden de los elementos sigue la secuencia del XSD (Encabezado, Detalle,
 * Referencia, TED, TmstFirma).
 * </p>
 *
 * @see com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto.XmlDsigSigner
 * @see com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto.TedGenerator
 * @since 1.0
 */
@Component
public class DteXmlBuilder {

    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
    private static final String RUT_SIN_RECEPTOR = "66666666-6";
    /** IndServicio 3 = boleta de ventas y servicios (formato de boletas v4.2). */
    private static final int IND_SERVICIO_VENTAS_Y_SERVICIOS = 3;

    @Value("${sii.emisor.giro:}")
    private String emisorGiro;

    @Value("${sii.emisor.acteco:}")
    private String emisorActeco;

    @Value("${sii.emisor.direccion:}")
    private String emisorDireccion;

    @Value("${sii.emisor.comuna:}")
    private String emisorComuna;

    @Value("${sii.receptor.direccion:}")
    private String receptorDireccion;

    @Value("${sii.receptor.comuna:}")
    private String receptorComuna;

    private final CompanyRepository companyRepository;

    public DteXmlBuilder(CompanyRepository companyRepository) {
        this.companyRepository = companyRepository;
    }

    /**
     * Identificador XML del documento ({@code Documento/@ID}); debe coincidir
     * con la referencia que firma {@code XmlDsigSigner}. Incluye el tipo para
     * que dos documentos con el mismo folio y distinto tipo no choquen dentro
     * de un sobre.
     */
    public static String documentId(Invoice invoice) {
        return "DTE_T" + invoice.getType().getCode() + "F" + invoice.getFolio();
    }

    public String buildDte(Invoice invoice, String tedXml) {
        return buildDte(invoice, DteExtras.empty(), tedXml, LocalDateTime.now());
    }

    public String buildDte(Invoice invoice, DteExtras extras, String tedXml, LocalDateTime timestamp) {
        DteExtras data = extras != null ? extras : DteExtras.empty();
        Company company = companyRepository.findById(invoice.getCompanyId()).orElse(null);
        boolean boleta = invoice.getType().isBoleta();

        StringBuilder sb = new StringBuilder();
        // Sin declaración XML: el DTE se embebe en el sobre, que ya la incluye.
        sb.append("<DTE version=\"1.0\" xmlns=\"http://www.sii.cl/SiiDte\">");
        sb.append("<Documento ID=\"").append(escape(documentId(invoice))).append("\">");

        sb.append("<Encabezado>");
        appendIdDoc(sb, invoice, data, boleta);
        appendEmisor(sb, invoice, company, boleta);
        appendReceptor(sb, invoice, data, boleta);
        appendTotales(sb, invoice, data, boleta);
        sb.append("</Encabezado>");

        appendDetalle(sb, invoice, data, boleta);
        appendReferencias(sb, data.referencias(), boleta);

        sb.append(tedXml != null ? tedXml : "");
        sb.append("<TmstFirma>").append(timestamp.format(TIMESTAMP)).append("</TmstFirma>");
        sb.append("</Documento>");
        sb.append("</DTE>");
        return sb.toString();
    }

    private void appendIdDoc(StringBuilder sb, Invoice invoice, DteExtras data, boolean boleta) {
        sb.append("<IdDoc>");
        sb.append("<TipoDTE>").append(invoice.getType().getCode()).append("</TipoDTE>");
        sb.append("<Folio>").append(invoice.getFolio()).append("</Folio>");
        sb.append("<FchEmis>").append(invoice.getDate().format(DateTimeFormatter.ISO_DATE)).append("</FchEmis>");
        if (boleta) {
            sb.append("<IndServicio>").append(IND_SERVICIO_VENTAS_Y_SERVICIOS).append("</IndServicio>");
        } else {
            appendIfPresent(sb, "TipoDespacho", data.tipoDespacho());
            appendIfPresent(sb, "IndTraslado", data.indTraslado());
            appendIfPresent(sb, "FmaPago", data.formaPago());
        }
        sb.append("</IdDoc>");
    }

    private void appendEmisor(StringBuilder sb, Invoice invoice, Company company, boolean boleta) {
        sb.append("<Emisor>");
        sb.append("<RUTEmisor>").append(escape(invoice.getIssuerRut())).append("</RUTEmisor>");
        String razonSocial = firstNonBlank(company != null ? company.getRazonSocial() : null,
                invoice.getBusinessName());
        String giro = firstNonBlank(company != null ? company.getGiro() : null, emisorGiro);
        if (boleta) {
            appendIfPresent(sb, "RznSocEmisor", truncate(razonSocial, 100));
            appendIfPresent(sb, "GiroEmisor", truncate(giro, 80));
        } else {
            appendIfPresent(sb, "RznSoc", truncate(razonSocial, 100));
            appendIfPresent(sb, "GiroEmis", truncate(giro, 80));
            appendIfPresent(sb, "Acteco", firstNonBlank(company != null ? company.getActeco() : null, emisorActeco));
        }
        appendIfPresent(sb, "DirOrigen", truncate(firstNonBlank(
                company != null ? company.getCommercialAddress() : null, emisorDireccion), 70));
        appendIfPresent(sb, "CmnaOrigen", truncate(firstNonBlank(
                company != null ? company.getComuna() : null, emisorComuna), 20));
        sb.append("</Emisor>");
    }

    private void appendReceptor(StringBuilder sb, Invoice invoice, DteExtras data, boolean boleta) {
        sb.append("<Receptor>");
        String rut = notBlank(invoice.getReceiverRut()) ? invoice.getReceiverRut() : RUT_SIN_RECEPTOR;
        sb.append("<RUTRecep>").append(escape(rut)).append("</RUTRecep>");
        appendIfPresent(sb, "RznSocRecep", truncate(invoice.getReceiverName(), 100));
        if (!boleta) {
            appendIfPresent(sb, "GiroRecep", truncate(data.giroReceptor(), 40));
        }
        appendIfPresent(sb, "DirRecep", truncate(firstNonBlank(data.direccionReceptor(), receptorDireccion), 70));
        appendIfPresent(sb, "CmnaRecep", truncate(firstNonBlank(data.comunaReceptor(), receptorComuna), 20));
        sb.append("</Receptor>");
    }

    private void appendTotales(StringBuilder sb, Invoice invoice, DteExtras data, boolean boleta) {
        InvoiceType type = invoice.getType();
        BigDecimal neto = whole(invoice.getNetAmount());
        BigDecimal iva = whole(invoice.getTaxAmount());
        BigDecimal total = whole(invoice.getTotalAmount());
        BigDecimal exento = type.isExento() ? total : whole(data.montoExento());

        sb.append("<Totales>");
        boolean conNeto = !type.isExento() && (neto.signum() > 0 || exento.signum() == 0);
        if (conNeto) {
            sb.append("<MntNeto>").append(neto.toPlainString()).append("</MntNeto>");
        }
        if (type.isExento() || exento.signum() > 0) {
            sb.append("<MntExe>").append(exento.toPlainString()).append("</MntExe>");
        }
        if (conNeto) {
            if (!boleta) {
                sb.append("<TasaIVA>").append(DteTotalsCalculator.IVA_PERCENT).append("</TasaIVA>");
            }
            sb.append("<IVA>").append(iva.toPlainString()).append("</IVA>");
        }
        sb.append("<MntTotal>").append(total.toPlainString()).append("</MntTotal>");
        sb.append("</Totales>");
    }

    private void appendDetalle(StringBuilder sb, Invoice invoice, DteExtras data, boolean boleta) {
        if (invoice.getItems() == null || invoice.getItems().isEmpty()) {
            sb.append("<Detalle>");
            sb.append("<NroLinDet>1</NroLinDet>");
            sb.append("<NmbItem>").append(escape(truncate(invoice.getItemsSummary(), 80))).append("</NmbItem>");
            sb.append("<MontoItem>").append(whole(invoice.getNetAmount()).toPlainString()).append("</MontoItem>");
            sb.append("</Detalle>");
            return;
        }

        boolean docExento = invoice.getType().isExento();
        List<InvoiceLine> items = invoice.getItems();
        for (int i = 0; i < items.size(); i++) {
            InvoiceLine line = items.get(i);
            sb.append("<Detalle>");
            sb.append("<NroLinDet>").append(i + 1).append("</NroLinDet>");
            if (notBlank(line.itemCode())) {
                sb.append("<CdgItem><TpoCodigo>INT1</TpoCodigo><VlrCodigo>")
                        .append(escape(truncate(line.itemCode(), 35))).append("</VlrCodigo></CdgItem>");
            }
            if (!docExento && data.isLineExempt(i)) {
                sb.append("<IndExe>1</IndExe>");
            }
            sb.append("<NmbItem>").append(escape(truncate(line.itemName(), 80))).append("</NmbItem>");
            sb.append("<QtyItem>").append(plain(line.quantity())).append("</QtyItem>");
            if (notBlank(line.unit())) {
                sb.append("<UnmdItem>").append(escape(truncate(line.unit(), 4))).append("</UnmdItem>");
            }
            sb.append("<PrcItem>").append(plain(line.price())).append("</PrcItem>");
            BigDecimal amount = line.amount() != null ? line.amount() : line.quantity().multiply(line.price());
            sb.append("<MontoItem>").append(whole(amount).toPlainString()).append("</MontoItem>");
            sb.append("</Detalle>");
        }
    }

    private void appendReferencias(StringBuilder sb, List<DteReference> referencias, boolean boleta) {
        int nro = 1;
        for (DteReference ref : referencias) {
            sb.append("<Referencia>");
            sb.append("<NroLinRef>").append(nro++).append("</NroLinRef>");
            sb.append("<TpoDocRef>").append(escape(ref.tpoDocRef().trim())).append("</TpoDocRef>");
            sb.append("<FolioRef>").append(escape(ref.folioRef().trim())).append("</FolioRef>");
            if (!boleta && ref.fchRef() != null) {
                sb.append("<FchRef>").append(ref.fchRef().format(DateTimeFormatter.ISO_DATE)).append("</FchRef>");
            }
            appendIfPresent(sb, "CodRef", ref.codRef());
            appendIfPresent(sb, "RazonRef", truncate(ref.razonRef(), 90));
            sb.append("</Referencia>");
        }
    }

    private static BigDecimal whole(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value.setScale(0, RoundingMode.HALF_UP);
    }

    private static String plain(BigDecimal value) {
        BigDecimal v = value.stripTrailingZeros();
        return (v.scale() < 0 ? v.setScale(0) : v).toPlainString();
    }

    private void appendIfPresent(StringBuilder sb, String tag, Object value) {
        if (value != null && notBlank(value.toString())) {
            sb.append("<").append(tag).append(">").append(escape(value.toString())).append("</").append(tag).append(">");
        }
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        String v = value.trim();
        return v.length() <= max ? v : v.substring(0, max);
    }

    private static String firstNonBlank(String preferred, String fallback) {
        return notBlank(preferred) ? preferred : fallback;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }
}
