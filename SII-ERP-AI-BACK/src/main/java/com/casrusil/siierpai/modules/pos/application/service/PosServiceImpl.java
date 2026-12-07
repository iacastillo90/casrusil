package com.casrusil.siierpai.modules.pos.application.service;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountConstants;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryBuilder;
import com.casrusil.siierpai.modules.integration_sii.application.service.DteEmissionService;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteEmissionCommand;
import com.casrusil.siierpai.modules.inventory.application.accounting.OperationalEntryRecorder;
import com.casrusil.siierpai.modules.inventory.application.service.InventoryUseCase;
import com.casrusil.siierpai.modules.inventory.domain.dto.StockMovementRequest;
import com.casrusil.siierpai.modules.inventory.domain.dto.StockMovementResponse;
import com.casrusil.siierpai.modules.inventory.domain.model.MovementType;
import com.casrusil.siierpai.modules.inventory.domain.model.Product;
import com.casrusil.siierpai.modules.inventory.domain.port.ProductRepositoryPort;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.modules.pos.domain.model.PosTransaction;
import com.casrusil.siierpai.modules.pos.domain.model.PosTransactionItem;
import com.casrusil.siierpai.modules.pos.domain.port.in.PosUseCase;
import com.casrusil.siierpai.modules.pos.domain.port.out.PosTransactionRepository;
import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Venta del punto de venta (ronda P4, B16).
 *
 * <p>Una venta es <b>una sola transacción</b> que:</p>
 * <ol>
 * <li>descuenta el stock de cada producto (salida de inventario al costo medio,
 * con bloqueo del producto: dos cajas no venden el mismo último ítem);</li>
 * <li>emite la boleta electrónica (DTE 39) con el servicio de emisión de A2:
 * folio del CAF, timbre y XML. La clave de idempotencia es la venta, así que un
 * reintento nunca consume otro folio;</li>
 * <li>registra el asiento: caja o banco contra ventas e IVA débito, y costo de
 * ventas contra mercaderías.</li>
 * </ol>
 *
 * <p>Si cualquiera de los tres pasos falla (sin stock, sin CAF de boletas, sin
 * perfil de empresa), no queda nada: ni venta, ni stock movido, ni folio
 * consumido, ni asiento.</p>
 *
 * <p><b>Fecha contable de la boleta.</b> La boleta se paga en el mesón: el
 * asiento se registra al vender, con la boleta como documento de origen. Si más
 * adelante el SII la acepta, la contabilización automática de ventas emitidas ve
 * que el documento ya tiene asiento y no lo duplica (índice único por documento
 * de origen).</p>
 */
@Service
public class PosServiceImpl implements PosUseCase {

    private static final Logger log = LoggerFactory.getLogger(PosServiceImpl.class);

    /** Medios de pago que entran a la caja física; el resto, al banco. */
    private static final Set<String> CASH_METHODS = Set.of("CASH", "EFECTIVO");
    private static final Set<String> KNOWN_METHODS = Set.of("CASH", "EFECTIVO", "CARD", "TARJETA", "DEBIT",
            "CREDIT", "TRANSFER", "TRANSFERENCIA");

    public static final String REFERENCE_TYPE = "POS";

    private final PosTransactionRepository transactionRepository;
    private final ProductRepositoryPort productRepository;
    private final InventoryUseCase inventoryUseCase;
    private final DteEmissionService dteEmissionService;
    private final InvoiceRepository invoiceRepository;
    private final OperationalEntryRecorder entryRecorder;

    public PosServiceImpl(PosTransactionRepository transactionRepository,
            ProductRepositoryPort productRepository,
            InventoryUseCase inventoryUseCase,
            DteEmissionService dteEmissionService,
            InvoiceRepository invoiceRepository,
            OperationalEntryRecorder entryRecorder) {
        this.transactionRepository = transactionRepository;
        this.productRepository = productRepository;
        this.inventoryUseCase = inventoryUseCase;
        this.dteEmissionService = dteEmissionService;
        this.invoiceRepository = invoiceRepository;
        this.entryRecorder = entryRecorder;
    }

    @Override
    @Transactional
    public PosTransaction registerSale(CompanyId companyId, String posTerminalId, String cashierName,
            String paymentMethod, List<PosTransactionItem> requestedItems) {
        String method = normalizeMethod(paymentMethod);
        List<SaleLine> lines = resolveLines(companyId, requestedItems);

        PosTransaction transaction = PosTransaction.create(companyId, blankTo(posTerminalId, "POS-1"),
                blankTo(cashierName, "Caja"), method,
                lines.stream().map(SaleLine::item).toList());
        String reference = "POS " + transaction.getId();

        // 1. Stock: salida al costo medio (bloquea cada producto hasta el fin de la transacción).
        BigDecimal costOfSales = BigDecimal.ZERO;
        for (SaleLine line : lines) {
            StockMovementResponse movement = inventoryUseCase.registerMovement(line.product().getId(),
                    StockMovementRequest.builder()
                            .type(MovementType.OUT)
                            .quantity(line.item().getQuantity())
                            .movementDate(transaction.getTransactionDate())
                            .referenceDocument(truncate(reference, 100))
                            .description(truncate("Venta POS " + transaction.getPosTerminalId(), 500))
                            .build(),
                    companyId.value().toString());
            if (movement.getTotalCost() != null) {
                costOfSales = costOfSales.add(movement.getTotalCost());
            }
        }

        // 2. Boleta electrónica (DTE 39) con el servicio de emisión: precios brutos.
        DteEmissionService.EmissionResult emission = dteEmissionService.emit("pos-" + transaction.getId(),
                new DteEmissionCommand(InvoiceType.BOLETA_ELECTRONICA, transaction.getTransactionDate().toLocalDate(),
                        null, null, null, null, null,
                        lines.stream().map(SaleLine::toDteLine).toList(),
                        List.of(), null, null, null));
        Invoice boleta = emission.invoice();
        // Se paga en el mesón: no queda como cuenta por cobrar.
        boleta.markAsPaid();
        invoiceRepository.save(boleta);

        // 3. Asiento de la venta.
        AccountingEntry entry = entryRecorder.record(buildEntry(transaction, boleta,
                costOfSales.setScale(0, RoundingMode.HALF_UP)));

        transaction.complete(boleta.getId(), boleta.getFolio(), entry.getId());
        PosTransaction saved = transactionRepository.save(transaction);
        log.info("Venta POS {}: boleta {} folio {}, asiento {}", saved.getId(), boleta.getId(), boleta.getFolio(),
                entry.getId());
        return saved;
    }

    private AccountingEntry buildEntry(PosTransaction transaction, Invoice boleta, BigDecimal costOfSales) {
        boolean cash = CASH_METHODS.contains(transaction.getPaymentMethod());
        AccountingEntryBuilder builder = new AccountingEntryBuilder();
        builder.addLine(cash ? AccountConstants.CAJA : AccountConstants.BANCO,
                cash ? "Caja Moneda Nacional" : "Banco Cuenta Corriente", boleta.getTotalAmount(), BigDecimal.ZERO);
        addCredit(builder, AccountConstants.IVA_DEBITO, "IVA Débito Fiscal", boleta.getTaxAmount());
        addCredit(builder, AccountConstants.VENTAS_NACIONALES, "Ventas Nacionales", boleta.getNetAmount());
        BigDecimal exempt = nz(boleta.getTotalAmount()).subtract(nz(boleta.getNetAmount()))
                .subtract(nz(boleta.getTaxAmount()));
        addCredit(builder, AccountConstants.VENTAS_EXENTAS, "Ventas Exentas", exempt);
        if (costOfSales.signum() > 0) {
            builder.addLine(OperationalEntryRecorder.COSTO_VENTAS, "Costo de Ventas General", costOfSales,
                    BigDecimal.ZERO);
            builder.addLine(OperationalEntryRecorder.MERCADERIAS, "Mercaderías", BigDecimal.ZERO, costOfSales);
        }
        String description = String.format("Venta POS boleta N° %d — %s", boleta.getFolio(),
                transaction.getPosTerminalId());
        return new AccountingEntry(
                null,
                transaction.getCompanyId(),
                boleta.getDate(),
                truncate(description, 255),
                transaction.getId().toString(),
                REFERENCE_TYPE,
                boleta.getReceiverRut(),
                "Cliente final",
                String.valueOf(InvoiceType.BOLETA_ELECTRONICA.getCode()),
                String.valueOf(boleta.getFolio()),
                "POSTED",
                builder.build(),
                EntryType.SALE,
                boleta.getId());
    }

    private static void addCredit(AccountingEntryBuilder builder, String code, String name, BigDecimal amount) {
        if (amount != null && amount.signum() > 0) {
            builder.addLine(code, name, BigDecimal.ZERO, amount);
        }
    }

    /** Valida cada ítem contra el inventario de la empresa. */
    private List<SaleLine> resolveLines(CompanyId companyId, List<PosTransactionItem> items) {
        if (items == null || items.isEmpty()) {
            throw new UnprocessableEntityException("La venta no tiene productos");
        }
        String company = companyId.value().toString();
        List<SaleLine> lines = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            PosTransactionItem item = items.get(i);
            String prefix = "ítem " + (i + 1) + ": ";
            if (item == null) {
                errors.add(prefix + "vacío");
                continue;
            }
            Optional<Product> product = findProduct(item.getProductId(), company);
            if (product.isEmpty()) {
                errors.add(prefix + "el producto '" + item.getProductId() + "' no existe en el inventario");
                continue;
            }
            BigDecimal quantity = item.getQuantity();
            if (quantity == null || quantity.signum() <= 0) {
                errors.add(prefix + "la cantidad debe ser mayor que cero");
                continue;
            }
            BigDecimal price = item.getUnitPrice() != null ? item.getUnitPrice() : product.get().getSalePrice();
            if (price == null || price.signum() <= 0) {
                errors.add(prefix + "el precio debe ser mayor que cero");
                continue;
            }
            Product p = product.get();
            lines.add(new SaleLine(p, new PosTransactionItem(item.getId() != null ? item.getId() : UUID.randomUUID(),
                    String.valueOf(p.getId()), p.getName(), quantity, price)));
        }
        if (!errors.isEmpty()) {
            throw new UnprocessableEntityException("No se puede registrar la venta: " + String.join("; ", errors));
        }
        return lines;
    }

    /** El POS envía el id del producto (como texto); también se acepta el SKU. */
    private Optional<Product> findProduct(String productId, String companyId) {
        if (productId == null || productId.isBlank()) {
            return Optional.empty();
        }
        String value = productId.trim();
        if (value.matches("\\d{1,18}")) {
            Optional<Product> byId = productRepository.findByIdAndCompanyId(Long.valueOf(value), companyId);
            if (byId.isPresent()) {
                return byId;
            }
        }
        return productRepository.findBySkuAndCompanyId(value, companyId);
    }

    private static String normalizeMethod(String paymentMethod) {
        String method = paymentMethod == null ? "" : paymentMethod.trim().toUpperCase(Locale.ROOT);
        if (method.isEmpty()) {
            throw new UnprocessableEntityException("Indica el medio de pago (CASH, CARD o TRANSFER)");
        }
        if (!KNOWN_METHODS.contains(method)) {
            throw new UnprocessableEntityException("Medio de pago desconocido: " + paymentMethod
                    + " (usa CASH, CARD o TRANSFER)");
        }
        return method;
    }

    @Override
    public List<PosTransaction> getTransactionsByCompany(CompanyId companyId) {
        return transactionRepository.findByCompanyId(companyId);
    }

    /**
     * Las ventas nuevas quedan completas al registrarse: no hay nada que
     * sincronizar. Las ventas antiguas en {@code PENDING_SYNC} (anteriores a P4)
     * no se procesan automáticamente: emitir hoy una boleta y mover stock por una
     * venta pasada falsearía fechas y folios. Se informa cuántas quedan.
     */
    @Override
    public int syncPendingTransactions(CompanyId companyId) {
        return transactionRepository.findPendingSync(companyId).size();
    }

    private static String blankTo(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private record SaleLine(Product product, PosTransactionItem item) {
        DteEmissionCommand.Line toDteLine() {
            return new DteEmissionCommand.Line(truncate(product.getName(), 80), truncate(product.getSku(), 35),
                    item.getQuantity(), item.getUnitPrice(), "UN", false);
        }
    }
}
