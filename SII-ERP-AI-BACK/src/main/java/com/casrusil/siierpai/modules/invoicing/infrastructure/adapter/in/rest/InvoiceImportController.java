package com.casrusil.siierpai.modules.invoicing.infrastructure.adapter.in.rest;

import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.CreateInvoiceUseCase;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import com.casrusil.siierpai.modules.partners.domain.model.Partner;
import com.casrusil.siierpai.modules.partners.domain.model.PartnerType;
import com.casrusil.siierpai.modules.partners.domain.port.out.PartnerRepository;

@RestController
@RequestMapping("/api/v1/invoices/import")
@PreAuthorize("hasAnyRole('ADMIN','SALES','ACCOUNTANT')")
public class InvoiceImportController {

    private static final Logger logger = LoggerFactory.getLogger(InvoiceImportController.class);
    private final CreateInvoiceUseCase createInvoiceUseCase;
    private final com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository accountRepository;
    private final PartnerRepository partnerRepository;
    private final com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository companyRepository;

    // Formato fecha SII: dd/MM/yyyy (ej: 30/09/2025)
    private static final DateTimeFormatter SII_DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public InvoiceImportController(CreateInvoiceUseCase createInvoiceUseCase,
            com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository accountRepository,
            PartnerRepository partnerRepository,
            com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository companyRepository) {
        this.createInvoiceUseCase = createInvoiceUseCase;
        this.accountRepository = accountRepository;
        this.partnerRepository = partnerRepository;
        this.companyRepository = companyRepository;
    }

    @PostMapping(value = { "", "/sii-csv" }, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImportResult> importSiiCsv(@RequestParam("file") MultipartFile file,
            @RequestParam("bookType") String bookType) {

        // La empresa sale del JWT (CompanyContext), nunca de un parámetro del cliente.
        CompanyId currentCompany = CompanyContext.requireCompanyId();
        UUID companyId = currentCompany.getValue();
        // RUT de la propia empresa para el lado emisor (ventas) o receptor (compras).
        String ownRut = companyRepository.findById(currentCompany)
                .map(c -> c.getRut())
                .orElseThrow(() -> new IllegalStateException("Empresa no encontrada"));

        if (file.isEmpty())
            return ResponseEntity.badRequest().body(new ImportResult(0, 0, "Archivo vacío"));

        TransactionType transactionType;
        if ("COMPRA".equalsIgnoreCase(bookType) || "PURCHASE".equalsIgnoreCase(bookType)) {
            transactionType = TransactionType.PURCHASE;
        } else if ("VENTA".equalsIgnoreCase(bookType) || "SALE".equalsIgnoreCase(bookType)) {
            transactionType = TransactionType.SALE;
        } else {
            return ResponseEntity.badRequest()
                    .body(new ImportResult(0, 0, "Tipo de libro inválido. Use COMPRA o VENTA"));
        }

        // 🔥 "GOD MODE": Pre-crear cuentas críticas ANTES de procesar nada
        // Esto evita condiciones de carrera y asegura que el 100% de las facturas pasen
        // CRITICAL: Usa transacción independiente para que persistan incluso si falla
        // una factura
        // El plan de cuentas completo (idempotente) garantiza las cuentas que usan los asientos automáticos.
        com.casrusil.siierpai.modules.accounting.infrastructure.seed.ChileanChartOfAccountsSeeder
                .seedAccountsForCompany(currentCompany, accountRepository);

        int successCount = 0;
        int errorCount = 0;
        List<String> errors = new ArrayList<>();

        // Configuración CSV para formato SII (delimitador punto y coma)
        // FIX: .setQuote(null) es vital para evitar que glosas con medidas (ej: 3")
        // rompan el parser
        CSVFormat format = CSVFormat.Builder.create()
                .setDelimiter(';')
                .setQuote(null)
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreHeaderCase(true)
                .setTrim(true)
                .build();

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(file.getInputStream(), StandardCharsets.ISO_8859_1)); // SII suele usar ISO-8859-1
                                                                                            // (ANSI)
                CSVParser csvParser = new CSVParser(reader, format)) {

            for (CSVRecord record : csvParser) {
                try {
                    // Mapeo dinámico según tipo de libro (Compra vs Venta tienen nombres de columna
                    // distintos)
                    Integer typeCode = Integer.parseInt(record.get("Tipo Doc"));
                    Long folio = Long.parseLong(record.get("Folio"));

                    // SII usa "Fecha Docto" en ambos, pero a veces varía
                    String dateStr = record.isMapped("Fecha Docto") ? record.get("Fecha Docto")
                            : record.get("Fecha Emision");
                    LocalDate date = LocalDate.parse(dateStr, SII_DATE_FORMATTER);

                    String issuerRut;
                    String receiverRut;

                    if (transactionType == TransactionType.PURCHASE) {
                        issuerRut = record.get("RUT Proveedor");
                        receiverRut = ownRut;
                    } else {
                        issuerRut = ownRut;
                        receiverRut = record.get("Rut cliente");
                    }

                    // Montos (Manejo de nulos y nombres variados)
                    BigDecimal netAmount = parseAmount(record, "Monto Neto");
                    BigDecimal taxAmount = parseAmount(record, "Monto IVA", "Monto IVA Recuperable");
                    BigDecimal totalAmount = parseAmount(record, "Monto Total", "Monto total"); // Ojo
                                                                                                // mayúscula/minúscula

                    // Extraer Razón Social
                    String businessName = null;
                    if (record.isMapped("Razon Social")) {
                        businessName = record.get("Razon Social");
                    } else if (record.isMapped("Razón Social")) {
                        businessName = record.get("Razón Social");
                    }

                    // 🔥 EJECUTAR AUTO-ENROLLMENT
                    // CRITICAL: Usa transacción independiente para que el Partner persista
                    boolean isSale = (transactionType == TransactionType.SALE);
                    String partnerRut = (transactionType == TransactionType.PURCHASE) ? issuerRut : receiverRut;
                    ensurePartnerExistsIsolated(new CompanyId(companyId), partnerRut, businessName, isSale);

                    Invoice invoice = Invoice.create(
                            new CompanyId(companyId),
                            InvoiceType.fromCode(typeCode),
                            folio,
                            issuerRut,
                            receiverRut,
                            businessName, // ✅ Nuevo campo
                            date,
                            netAmount,
                            taxAmount,
                            totalAmount,
                            BigDecimal.ZERO,
                            BigDecimal.ZERO,
                            Invoice.ORIGIN_MANUAL,
                            transactionType,
                            Collections.emptyList());

                    createInvoiceUseCase.createInvoice(invoice);
                    successCount++;
                } catch (Exception e) {
                    errorCount++;
                    String errorMsg = e.getMessage();
                    // Log full stack trace for debugging
                    logger.error("Error procesando fila {}: {}", record.getRecordNumber(), errorMsg, e);
                    errors.add("Fila " + record.getRecordNumber() + ": " + errorMsg);
                }
            }
        } catch (Exception e) {
            logger.error("Error reading CSV", e);
            return ResponseEntity.badRequest().body(
                    new ImportResult(successCount, errorCount, "Error crítico al leer archivo: " + e.getMessage()));
        }

        String msg = String.format("Procesado: %d éxitos, %d errores. %s", successCount, errorCount,
                String.join(" | ", errors));
        return ResponseEntity.ok(new ImportResult(successCount, errorCount, msg));
    }

    private BigDecimal parseAmount(CSVRecord record, String... possibleHeaders) {
        for (String header : possibleHeaders) {
            // Check if mapped AND has value (case insensitive check logic is in parser
            // options)
            if (record.isMapped(header)) {
                String val = record.get(header);
                if (val != null && !val.trim().isEmpty()) {
                    try {
                        // Remove thousands separators (.) and replace decimal separator (,) with (.)
                        String clean = val.replace(".", "").replace(",", ".");
                        return new BigDecimal(clean);
                    } catch (NumberFormatException e) {
                        // Log warning if needed, or return ZERO
                    }
                }
            }
        }
        return BigDecimal.ZERO;
    }

    public record ImportResult(int successCount, int errorCount, String message) {
    }


    /**
     * 🧠 AUTO-ENROLLMENT: Registra al socio comercial automáticamente.
     * 
     * Se llama desde este mismo controlador, así que una anotación transaccional aquí no
     * tendría efecto (el proxy de Spring no intercepta llamadas internas).
     */
    public void ensurePartnerExistsIsolated(CompanyId companyId, String rut, String name, boolean isSale) {
        if (rut == null || rut.isBlank() || "EMPRESA_PROPIA".equals(rut))
            return;

        try {
            // 1. Determinar el Rol basado en el contexto de importación
            PartnerType type = isSale ? PartnerType.CUSTOMER : PartnerType.SUPPLIER;

            // 2. Buscar si ya existe (por RUT y Empresa)
            var existingPartner = partnerRepository.findByCompanyIdAndRut(companyId, rut);

            if (existingPartner.isEmpty()) {
                logger.info("🆕 Nuevo Socio Detectado: {} ({}) - Tipo: {}", name, rut, type);
                // Adapt to existing Partner model: create first, then add type
                Partner newPartner = Partner.create(companyId, rut, name != null ? name : "Sin Nombre");
                newPartner.addType(type);
                partnerRepository.save(newPartner);
                logger.info("✅ Partner {} creado y confirmado en BD", rut);
            } else {
                // Update existing partner if needed (e.g. add new role or update name)
                Partner partner = existingPartner.get();
                boolean updated = false;

                if (!partner.getTypes().contains(type)) {
                    partner.addType(type);
                    updated = true;
                }

                if (name != null && !name.isBlank()) {
                    partner.updateName(name);
                    updated = true;
                }

                if (updated) {
                    partnerRepository.save(partner);
                    logger.debug("✅ Partner {} actualizado", rut);
                }
            }
        } catch (Exception e) {
            logger.error("Error procesando partner {}: {}", rut, e.getMessage(), e);
            // No lanzar excepción para no romper la importación
        }
    }
}
