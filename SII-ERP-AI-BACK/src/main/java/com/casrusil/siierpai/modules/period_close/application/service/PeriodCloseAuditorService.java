package com.casrusil.siierpai.modules.period_close.application.service;

import com.casrusil.siierpai.modules.accounting.application.listener.InvoiceAccountingListener;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.PeriodClosingService;
import com.casrusil.siierpai.modules.bankingsync.domain.model.BankTransaction;
import com.casrusil.siierpai.modules.bankingsync.domain.port.out.BankTransactionRepository;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.modules.period_close.domain.dto.PeriodAuditResponse;
import com.casrusil.siierpai.modules.period_close.domain.dto.PeriodCloseRequest;
import com.casrusil.siierpai.modules.period_close.domain.model.PeriodAuditLog;
import com.casrusil.siierpai.modules.period_close.domain.port.PeriodAuditLogRepositoryPort;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Auditoría previa al cierre mensual y ejecución del cierre.
 *
 * <p>Antes la auditoría agregaba siempre dos discrepancias inventadas y el cierre
 * no hacía nada. Ahora revisa datos reales del período:
 * <ul>
 * <li>que el período no esté ya cerrado;</li>
 * <li>asientos descuadrados (debe distinto del haber);</li>
 * <li>facturas y notas del período sin asiento contable;</li>
 * <li>movimientos bancarios del período sin conciliar.</li>
 * </ul>
 * El cierre delega en {@link PeriodClosingService}, que salda las cuentas de
 * resultado y bloquea el período.
 *
 * <p>La depreciación no se calcula aquí: no existe un registro de activo fijo.
 */
@Service
@RequiredArgsConstructor
public class PeriodCloseAuditorService implements PeriodCloseUseCase {

    private final PeriodAuditLogRepositoryPort auditLogRepository;
    private final AiIntegrationService aiIntegrationService;
    private final AccountingEntryRepository accountingEntryRepository;
    private final InvoiceRepository invoiceRepository;
    private final BankTransactionRepository bankTransactionRepository;
    private final PeriodClosingService periodClosingService;

    @Override
    @Transactional
    public PeriodAuditResponse auditPeriod(PeriodCloseRequest request, String companyIdValue) {
        YearMonth period = YearMonth.of(request.getYear(), request.getMonth());
        CompanyId companyId = new CompanyId(UUID.fromString(companyIdValue));
        LocalDate start = period.atDay(1);
        LocalDate end = period.atEndOfMonth();
        List<String> discrepancies = new ArrayList<>();

        if (periodClosingService.isPeriodClosed(companyId, period)) {
            discrepancies.add("El período " + period + " ya está cerrado.");
        }

        for (AccountingEntry entry : accountingEntryRepository.findByCompanyIdAndEntryDateBetween(companyId, start, end)) {
            BigDecimal debit = BigDecimal.ZERO;
            BigDecimal credit = BigDecimal.ZERO;
            for (AccountingEntryLine line : entry.getLines()) {
                debit = debit.add(line.debit());
                credit = credit.add(line.credit());
            }
            if (debit.compareTo(credit) != 0) {
                discrepancies.add("Asiento descuadrado del " + entry.getEntryDate() + " (" + entry.getDescription()
                        + "): debe " + debit + ", haber " + credit + ".");
            }
        }

        for (Invoice invoice : invoiceRepository.findByCompanyIdAndDateBetween(companyId, start, end)) {
            if (invoice.getType() == InvoiceType.GUIA_DESPACHO_ELECTRONICA) {
                continue;
            }
            if (!accountingEntryRepository.existsByReference(companyId, InvoiceAccountingListener.REFERENCE_TYPE,
                    invoice.getId().toString())) {
                discrepancies.add("Documento tipo " + invoice.getType().getCode() + " folio " + invoice.getFolio()
                        + " del " + invoice.getDate() + " sin asiento contable.");
            }
        }

        List<BankTransaction> pendingBank = bankTransactionRepository.findByCompanyId(companyId).stream()
                .filter(t -> t.getTransactionDate() != null
                        && YearMonth.from(t.getTransactionDate()).equals(period))
                .filter(t -> "UNRECONCILED".equals(t.getStatus()))
                .toList();
        if (!pendingBank.isEmpty()) {
            BigDecimal total = pendingBank.stream().map(BankTransaction::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            discrepancies.add(pendingBank.size() + " movimientos bancarios sin conciliar (neto " + total + ").");
        }

        String aiRecommendation = aiIntegrationService.analyzeMismatches(discrepancies, companyIdValue);

        PeriodAuditLog auditLog = PeriodAuditLog.builder()
                .companyId(companyIdValue)
                .period(period)
                .auditDate(LocalDateTime.now())
                .issuesFound(discrepancies)
                .isResolved(discrepancies.isEmpty())
                .build();
        auditLogRepository.save(auditLog);

        return PeriodAuditResponse.builder()
                .period(period.toString())
                .issuesFound(discrepancies)
                .readyToClose(discrepancies.isEmpty())
                .aiRecommendation(aiRecommendation)
                .build();
    }

    @Override
    @Transactional
    public void executeClose(PeriodCloseRequest request, String companyIdValue) {
        YearMonth period = YearMonth.of(request.getYear(), request.getMonth());

        PeriodAuditLog log = auditLogRepository.findByPeriodAndCompanyId(period, companyIdValue)
                .orElseThrow(() -> new IllegalStateException("Primero hay que auditar el período " + period + "."));
        if (!log.isResolved()) {
            throw new IllegalStateException("No se puede cerrar " + period + ": la auditoría tiene observaciones pendientes.");
        }

        periodClosingService.closePeriod(new CompanyId(UUID.fromString(companyIdValue)), period,
                UserContext.requireAuthenticatedUserId());
    }
}
