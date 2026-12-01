package com.casrusil.siierpai.modules.integration_sii.infrastructure.xml;

import com.casrusil.siierpai.modules.integration_sii.domain.model.Caf;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteEmissionCommand;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteExtras;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteReference;
import com.casrusil.siierpai.modules.integration_sii.domain.model.SiiCertificate;
import com.casrusil.siierpai.modules.integration_sii.domain.service.DteEmissionCommandValidator;
import com.casrusil.siierpai.modules.integration_sii.domain.service.DteInvoiceFactory;
import com.casrusil.siierpai.modules.integration_sii.domain.service.DteTotalsCalculator;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto.Pkcs12Handler;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto.TedGenerator;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto.XmlDsigSigner;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mockito;

import javax.xml.XMLConstants;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.interfaces.RSAPublicKey;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Un caso por tipo de DTE emitible (33, 34, 39, 41, 52, 56, 61):
 * <ol>
 * <li>el XML generado es idéntico al XML de referencia versionado en
 * {@code src/test/resources/dte/referencia/} (fechas, llave y certificado
 * fijos, así que el timbre también es reproducible);</li>
 * <li>el DTE firmado y su sobre validan contra el XSD oficial del SII:
 * {@code EnvioDTE_v10.xsd} (+ {@code DTE_v10.xsd}) para facturas, notas y
 * guías; {@code EnvioBOLETA_v11.xsd} para boletas.</li>
 * </ol>
 *
 * <p>
 * Para regenerar las referencias tras un cambio intencional:
 * {@code ./gradlew test --tests '*DteTiposReferenciaXsdTest' -Ddte.referencia.actualizar=true}
 * y revisar el diff.
 * </p>
 */
class DteTiposReferenciaXsdTest {

    private static final LocalDate FECHA = LocalDate.of(2026, 11, 30);
    private static final LocalDateTime TIMBRE = LocalDateTime.of(2026, 11, 30, 10, 15, 0);
    private static final CompanyId COMPANY = new CompanyId(UUID.fromString("00000000-0000-0000-0000-0000000000a2"));
    private static final String RUT_EMISOR = "76123456-0";
    private static final Path REFERENCIAS = Path.of("src/test/resources/dte/referencia");

    private static SiiCertificate certificate;
    private static DteXmlBuilder builder;
    private static final TedGenerator ted = new TedGenerator();
    private static final XmlDsigSigner signer = new XmlDsigSigner();
    private static final EnvioDteBuilder envio = new EnvioDteBuilder();
    private static Schema envioDteSchema;
    private static Schema envioBoletaSchema;

    enum Caso {
        FACTURA_33, FACTURA_EXENTA_34, BOLETA_39, BOLETA_EXENTA_41, GUIA_52, NOTA_DEBITO_56, NOTA_CREDITO_61
    }

    @BeforeAll
    static void setUp() throws Exception {
        try (InputStream is = DteTiposReferenciaXsdTest.class.getResourceAsStream("/fixtures/dummy.p12")) {
            assertNotNull(is);
            certificate = new Pkcs12Handler().loadCertificate(is, "password");
        }
        Company company = Mockito.mock(Company.class);
        Mockito.when(company.getRut()).thenReturn(RUT_EMISOR);
        Mockito.when(company.getRazonSocial()).thenReturn("Comercial Ñandú SpA");
        Mockito.when(company.getGiro()).thenReturn("Venta al por menor de artículos de ferretería");
        Mockito.when(company.getActeco()).thenReturn("475201");
        Mockito.when(company.getCommercialAddress()).thenReturn("Av. Libertador 1234");
        Mockito.when(company.getComuna()).thenReturn("Santiago");
        CompanyRepository companies = Mockito.mock(CompanyRepository.class);
        Mockito.when(companies.findById(COMPANY)).thenReturn(Optional.of(company));
        builder = new DteXmlBuilder(companies);

        SchemaFactory factory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
        envioDteSchema = factory.newSchema(DteTiposReferenciaXsdTest.class.getResource("/xsd/EnvioDTE_v10.xsd"));
        envioBoletaSchema = factory.newSchema(DteTiposReferenciaXsdTest.class.getResource("/xsd/EnvioBOLETA_v11.xsd"));
    }

    @ParameterizedTest
    @EnumSource(Caso.class)
    void xmlCoincideConReferenciaYValidaContraXsdOficial(Caso caso) throws Exception {
        DteEmissionCommand command = command(caso);
        DteEmissionCommandValidator.validate(command, FECHA);

        DteTotalsCalculator.Totals totals = DteTotalsCalculator.calculate(command.type(), command.lines());
        Invoice invoice = DteInvoiceFactory.buildInvoice(COMPANY, RUT_EMISOR, "Comercial Ñandú SpA", command,
                totals, FECHA).withFolio(folio(caso));
        DteExtras extras = DteInvoiceFactory.buildExtras(command, totals);

        String tedXml = ted.generateTedXml(invoice, caf(command.type()), TIMBRE);
        String dteXml = builder.buildDte(invoice, extras, tedXml, TIMBRE);

        assertReferencia(caso, dteXml);

        String signedDte = signer.signXml(dteXml, DteXmlBuilder.documentId(invoice), certificate);
        String sobre = envio.wrap(List.of(new EnvioDteBuilder.SignedDte(command.type().getCode(), signedDte)),
                new EnvioDteBuilder.Caratula(RUT_EMISOR, "12345678-5", LocalDate.of(2026, 1, 15), 0));
        String sobreFirmado = signer.signXml(sobre, "SetDoc", certificate);

        Schema schema = command.type().isBoleta() ? envioBoletaSchema : envioDteSchema;
        byte[] bytes = sobreFirmado.getBytes(StandardCharsets.ISO_8859_1);
        assertDoesNotThrow(() -> schema.newValidator().validate(new StreamSource(new ByteArrayInputStream(bytes))),
                "El sobre de " + caso + " no valida contra el XSD oficial");
    }

    /** Control: el validador sí rechaza un sobre inválido (boleta sin IndServicio). */
    @org.junit.jupiter.api.Test
    void xsdRechazaBoletaSinIndServicio() throws Exception {
        DteEmissionCommand command = command(Caso.BOLETA_39);
        DteTotalsCalculator.Totals totals = DteTotalsCalculator.calculate(command.type(), command.lines());
        Invoice invoice = DteInvoiceFactory.buildInvoice(COMPANY, RUT_EMISOR, "X", command, totals, FECHA)
                .withFolio(1L);
        String dteXml = builder.buildDte(invoice, DteInvoiceFactory.buildExtras(command, totals),
                ted.generateTedXml(invoice, caf(command.type()), TIMBRE), TIMBRE)
                .replace("<IndServicio>3</IndServicio>", "");
        String signed = signer.signXml(dteXml, DteXmlBuilder.documentId(invoice), certificate);
        String sobre = signer.signXml(envio.wrap(List.of(new EnvioDteBuilder.SignedDte(39, signed)),
                new EnvioDteBuilder.Caratula(RUT_EMISOR, "12345678-5", LocalDate.of(2026, 1, 15), 0)), "SetDoc",
                certificate);
        byte[] bytes = sobre.getBytes(StandardCharsets.ISO_8859_1);
        org.junit.jupiter.api.Assertions.assertThrows(org.xml.sax.SAXException.class,
                () -> envioBoletaSchema.newValidator().validate(new StreamSource(new ByteArrayInputStream(bytes))));
    }

    private static void assertReferencia(Caso caso, String xml) throws Exception {
        Path file = REFERENCIAS.resolve(caso.name().toLowerCase() + ".xml");
        String pretty = xml.replace("><", ">\n<") + "\n";
        if (Boolean.getBoolean("dte.referencia.actualizar") || !Files.exists(file)) {
            Files.createDirectories(file.getParent());
            Files.writeString(file, pretty, StandardCharsets.UTF_8);
        }
        assertEquals(Files.readString(file, StandardCharsets.UTF_8), pretty,
                "El XML de " + caso + " cambió respecto de la referencia " + file);
    }

    private static long folio(Caso caso) {
        return 100 + caso.ordinal();
    }

    /** CAF con la llave del certificado de prueba, para que el timbre sea reproducible. */
    private static Caf caf(InvoiceType type) {
        RSAPublicKey pub = (RSAPublicKey) certificate.certificate().getPublicKey();
        String cafXml = "<AUTORIZACION><CAF version=\"1.0\"><DA><RE>" + RUT_EMISOR + "</RE><RS>COMERCIAL NANDU SPA</RS>"
                + "<TD>" + type.getCode() + "</TD><RNG><D>1</D><H>1000</H></RNG><FA>2026-01-15</FA>"
                + "<RSAPK><M>" + Base64.getEncoder().encodeToString(pub.getModulus().toByteArray()) + "</M>"
                + "<E>" + Base64.getEncoder().encodeToString(pub.getPublicExponent().toByteArray()) + "</E></RSAPK>"
                + "<IDK>100</IDK></DA><FRMA algoritmo=\"SHA1withRSA\">"
                + Base64.getEncoder().encodeToString(new byte[64]) + "</FRMA></CAF></AUTORIZACION>";
        return new Caf(cafXml, 1L, 1000L, certificate.privateKey(), String.valueOf(type.getCode()),
                LocalDate.of(2026, 1, 15), null);
    }

    private static DteEmissionCommand command(Caso caso) {
        DteEmissionCommand.Line taladro = line("Taladro percutor 650W", "TAL-650", "2", "45990", false);
        DteEmissionCommand.Line instalacion = line("Instalación en domicilio", null, "1", "15000", true);
        return switch (caso) {
            case FACTURA_33 -> new DteEmissionCommand(InvoiceType.FACTURA_ELECTRONICA, FECHA, "77888999-4",
                    "Constructora Los Álamos Ltda.", "Construcción", "Calle Uno 55", "Providencia",
                    List.of(taladro, instalacion), List.of(), null, 2, 1);
            case FACTURA_EXENTA_34 -> new DteEmissionCommand(InvoiceType.FACTURA_NO_AFECTA_O_EXENTA_ELECTRONICA, FECHA,
                    "77888999-4", "Constructora Los Álamos Ltda.", "Construcción", null, null,
                    List.of(line("Capacitación SENCE", null, "1", "120000", false)), List.of(), null, null, 2);
            case BOLETA_39 -> new DteEmissionCommand(InvoiceType.BOLETA_ELECTRONICA, FECHA, null, null, null, null,
                    null, List.of(line("Martillo carpintero", "MAR-1", "1", "11900", false),
                            line("Clavos 2\" caja", null, "3", "1990", false)), List.of(), null, null, null);
            case BOLETA_EXENTA_41 -> new DteEmissionCommand(InvoiceType.BOLETA_EXENTA_ELECTRONICA, FECHA, null, null,
                    null, null, null, List.of(line("Clase de taller", null, "1", "8000", false)), List.of(), null,
                    null, null);
            case GUIA_52 -> new DteEmissionCommand(InvoiceType.GUIA_DESPACHO_ELECTRONICA, FECHA, "77888999-4",
                    "Constructora Los Álamos Ltda.", "Construcción", "Obra Camino Real 900", "Colina",
                    List.of(taladro), List.of(), 1, 2, null);
            case NOTA_DEBITO_56 -> new DteEmissionCommand(InvoiceType.NOTA_DEBITO_ELECTRONICA, FECHA, "77888999-4",
                    "Constructora Los Álamos Ltda.", "Construcción", null, null,
                    List.of(line("Intereses por mora", null, "1", "4500", false)),
                    List.of(new DteReference("33", "100", FECHA, DteReference.COD_CORRIGE_MONTOS,
                            "Intereses por pago fuera de plazo")), null, null, null);
            case NOTA_CREDITO_61 -> new DteEmissionCommand(InvoiceType.NOTA_CREDITO_ELECTRONICA, FECHA, "77888999-4",
                    "Constructora Los Álamos Ltda.", "Construcción", null, null,
                    List.of(taladro, instalacion),
                    List.of(new DteReference("33", "100", FECHA, DteReference.COD_ANULA, "Anula factura 100")),
                    null, null, null);
        };
    }

    private static DteEmissionCommand.Line line(String nombre, String codigo, String qty, String precio,
            boolean exento) {
        return new DteEmissionCommand.Line(nombre, codigo, new BigDecimal(qty), new BigDecimal(precio), "UN", exento);
    }
}
