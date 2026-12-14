package com.casrusil.siierpai.modules.accounting.application.service;

import com.casrusil.siierpai.modules.accounting.domain.dto.PartnerPaymentRequest;
import com.casrusil.siierpai.modules.accounting.domain.dto.PartnerPaymentResponse;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountConstants;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryService;
import com.casrusil.siierpai.modules.accounting.domain.service.PeriodClosingService;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.PaymentStatus;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException;
import com.casrusil.siierpai.shared.domain.exception.ErrorCodes;
import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;
import com.casrusil.siierpai.shared.util.ClpFormat;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Registro de pagos de facturas (cobros de ventas y pagos de compras).
 *
 * <p>Cada pago es un asiento con el RUT de la contraparte, para que las cuentas
 * corrientes (calculadas desde los asientos) lo descuenten:</p>
 * <ul>
 * <li>Venta: D Banco o Caja / H Clientes Nacionales (110501).</li>
 * <li>Compra: D Proveedores Nacionales (210101) / H Banco o Caja.</li>
 * </ul>
 * <p>Se admiten pagos parciales. Cuando el saldo de la factura llega a 0, la
 * factura queda PAID. El asiento lleva {@code referenceType = PAYMENT} y
 * {@code referenceId = id de la factura}: así se calcula el saldo de cada factura
 * y la conciliación bancaria encuentra el movimiento en Banco.</p>
 */
@Service
public class PartnerPaymentService {

    public static final String REFERENCE_TYPE = "PAYMENT";
    private static final Set<Integer> CREDIT_NOTES = Set.of(61, 112);

    private final InvoiceRepository invoiceRepository;
    private final AccountingEntryRepository entryRepository;
    private final AccountingEntryService accountingEntryService;
    private final PeriodClosingService periodClosingService;

    public PartnerPaymentService(InvoiceRepository invoiceRepository, AccountingEntryRepository entryRepository,
            AccountingEntryService accountingEntryService, PeriodClosingService periodClosingService) {
        this.invoiceRepository = invoiceRepository;
        this.entryRepository = entryRepository;
        this.accountingEntryService = accountingEntryService;
        this.periodClosingService = periodClosingService;
    }

    @Transactional
    public PartnerPaymentResponse register(CompanyId companyId, PartnerPaymentRequest request) {
        if (request == null || request.invoiceId() == null) {
            throw new UnprocessableEntityException("Indica la factura que se paga (invoiceId).");
        }
        // Una factura de otra empresa responde igual que una inexistente.
        Invoice invoice = invoiceRepository.findById(request.invoiceId())
                .filter(i -> companyId.equals(i.getCompanyId()))
                .orElseThrow(() -> new ResourceNotFoundException("La factura no existe en tu empresa."));

        String account = cashAccount(request.cuenta());
        if (request.fecha() == null) {
            throw new UnprocessableEntityException("Indica la fecha del pago.");
        }
        BigDecimal amount = request.monto() == null ? null : request.monto().setScale(0, RoundingMode.HALF_UP);
        if (amount == null || amount.signum() <= 0) {
            throw new UnprocessableEntityException("El monto del pago debe ser mayor que cero.")
                    .withErrorCode(ErrorCodes.PAYMENT_INVALID_AMOUNT);
        }
        int type = invoice.getType() != null ? invoice.getType().getCode() : -1;
        if (CREDIT_NOTES.contains(type)) {
            throw new UnprocessableEntityException("Una nota de crédito no se paga: rebaja el saldo de su factura.");
        }
        if (periodClosingService.isPeriodClosed(companyId, YearMonth.from(request.fecha()))) {
            throw new UnprocessableEntityException("El período " + YearMonth.from(request.fecha())
                    + " está cerrado: registra el pago con una fecha de un período abierto.")
                    .withErrorCode(ErrorCodes.PAYMENT_PERIOD_CLOSED);
        }
        if (!entryRepository.existsBySourceDocument(companyId, invoice.getId())) {
            throw new UnprocessableEntityException("La factura todavía no tiene asiento contable (p. ej. una "
                    + "factura emitida que el SII aún no acepta): no se puede registrar su pago.")
                    .withErrorCode(ErrorCodes.PAYMENT_INVOICE_NOT_POSTED);
        }

        boolean sale = invoice.getTransactionType() == TransactionType.SALE;
        BigDecimal paid = paidSoFar(companyId, invoice, sale);
        BigDecimal balance = invoice.getTotalAmount().subtract(paid).max(BigDecimal.ZERO);
        if (amount.compareTo(balance) > 0) {
            // B32: montos en CLP y código estable para que el front lo traduzca.
            throw new UnprocessableEntityException("El monto " + ClpFormat.format(amount)
                    + " supera el saldo pendiente de la factura (" + ClpFormat.format(balance) + ").")
                    .withErrorCode(ErrorCodes.PAYMENT_EXCEEDS_BALANCE);
        }

        String counterpartRut = sale ? invoice.getReceiverRut() : invoice.getIssuerRut();
        String counterpartName = sale && invoice.getReceiverName() != null && !invoice.getReceiverName().isBlank()
                ? invoice.getReceiverName()
                : invoice.getBusinessName();
        String accountName = AccountConstants.BANCO.equals(account) ? "Banco Cuenta Corriente" : "Caja";
        List<AccountingEntryLine> lines = sale
                ? List.of(AccountingEntryLine.debit(account, accountName, amount),
                        AccountingEntryLine.credit(AccountConstants.CLIENTES_NACIONALES, "Clientes Nacionales", amount))
                : List.of(AccountingEntryLine.debit(AccountConstants.PROVEEDORES_NACIONALES, "Proveedores Nacionales",
                        amount), AccountingEntryLine.credit(account, accountName, amount));
        String description = String.format("%s factura N° %s%s", sale ? "Cobro" : "Pago", invoice.getFolio(),
                counterpartName != null ? " — " + counterpartName : "");
        AccountingEntry entry = new AccountingEntry(
                null,
                companyId,
                request.fecha(),
                description.length() > 255 ? description.substring(0, 255) : description,
                invoice.getId().toString(),
                REFERENCE_TYPE,
                counterpartRut,
                counterpartName,
                invoice.getType() != null ? String.valueOf(invoice.getType().getCode()) : null,
                String.valueOf(invoice.getFolio()),
                "POSTED",
                lines,
                EntryType.NORMAL,
                null); // sin source_document_id: ese índice único es del asiento de la factura
        accountingEntryService.recordEntry(entry);

        BigDecimal remaining = balance.subtract(amount);
        if (remaining.signum() == 0 && invoice.getStatus() != PaymentStatus.PAID) {
            invoice.markAsPaid();
            invoiceRepository.save(invoice);
        }
        return new PartnerPaymentResponse(entry.getId(), invoice.getId(), request.fecha(), amount,
                AccountConstants.BANCO.equals(account) ? "BANCO" : "CAJA", balance, remaining,
                remaining.signum() == 0 ? PaymentStatus.PAID.name() : PaymentStatus.PENDING.name());
    }

    /** Lo ya pagado de una factura: asientos PAYMENT que la referencian, en la cuenta de la contraparte. */
    private BigDecimal paidSoFar(CompanyId companyId, Invoice invoice, boolean sale) {
        String partnerAccount = sale ? AccountConstants.CLIENTES_NACIONALES : AccountConstants.PROVEEDORES_NACIONALES;
        BigDecimal paid = BigDecimal.ZERO;
        for (AccountingEntry e : entryRepository.findByReference(companyId, REFERENCE_TYPE,
                invoice.getId().toString())) {
            for (AccountingEntryLine l : e.getLines()) {
                if (partnerAccount.equals(l.accountCode())) {
                    paid = paid.add(sale ? l.credit().subtract(l.debit()) : l.debit().subtract(l.credit()));
                }
            }
        }
        return paid;
    }

    private static String cashAccount(String cuenta) {
        String c = cuenta == null ? "" : cuenta.trim().toUpperCase(Locale.ROOT);
        return switch (c) {
            case "BANCO" -> AccountConstants.BANCO;
            case "CAJA" -> AccountConstants.CAJA;
            default -> throw new UnprocessableEntityException("La cuenta del pago debe ser BANCO o CAJA.");
        };
    }
}
