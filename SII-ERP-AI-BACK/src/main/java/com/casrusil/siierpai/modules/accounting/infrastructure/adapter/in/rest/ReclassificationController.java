package com.casrusil.siierpai.modules.accounting.infrastructure.adapter.in.rest;

import com.casrusil.siierpai.modules.accounting.application.service.ReclassificationService;
import com.casrusil.siierpai.modules.accounting.application.service.ReclassificationService.PendingAccount;
import com.casrusil.siierpai.modules.accounting.application.service.ReclassificationService.ReclassifyCommand;
import com.casrusil.siierpai.modules.accounting.infrastructure.adapter.in.rest.dto.AccountingEntryApiDto;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Reclasificación de 4299 Ingresos por clasificar y 5299 Gastos por clasificar.
 *
 * <ul>
 * <li>{@code GET /api/v1/accounting/reclassifications/pending[?accountCode=4299|5299]}:
 * movimientos pendientes por cuenta, con saldo, total pendiente y si su período está
 * cerrado.</li>
 * <li>{@code POST /api/v1/accounting/reclassifications}: genera el asiento de
 * reclasificación a la cuenta destino (201 con el asiento).</li>
 * <li>{@code POST /api/v1/accounting/reclassifications/{entryId}/reverse}: deshace una
 * reclasificación (201 con el asiento de reversa).</li>
 * </ul>
 * La empresa sale siempre de {@link CompanyContext}. Roles: ADMIN y ACCOUNTANT.
 */
@RestController
@RequestMapping("/api/v1/accounting/reclassifications")
@PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT')")
public class ReclassificationController {

    private final ReclassificationService service;

    public ReclassificationController(ReclassificationService service) {
        this.service = service;
    }

    @GetMapping("/pending")
    public ResponseEntity<List<PendingAccount>> pending(@RequestParam(required = false) String accountCode) {
        return ResponseEntity.ok(service.listPending(CompanyContext.requireCompanyId(), accountCode));
    }

    @PostMapping
    public ResponseEntity<AccountingEntryApiDto> reclassify(@RequestBody ReclassifyRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Falta el cuerpo de la solicitud.");
        }
        var entry = service.reclassify(CompanyContext.requireCompanyId(), new ReclassifyCommand(
                request.sourceEntryId(), request.sourceAccountCode(), request.targetAccountCode(), request.amount(),
                request.date(), request.description()));
        return ResponseEntity.status(HttpStatus.CREATED).body(AccountingEntryApiDto.from(entry));
    }

    @PostMapping("/{entryId}/reverse")
    public ResponseEntity<AccountingEntryApiDto> reverse(@PathVariable UUID entryId,
            @RequestBody(required = false) ReverseRequest request) {
        var reversal = service.reverse(CompanyContext.requireCompanyId(), entryId,
                request != null ? request.date() : null);
        return ResponseEntity.status(HttpStatus.CREATED).body(AccountingEntryApiDto.from(reversal));
    }

    /**
     * @param sourceEntryId     asiento con saldo en 4299/5299 (de la lista de pendientes)
     * @param sourceAccountCode 4299 o 5299; opcional si el asiento tiene saldo en una sola
     * @param targetAccountCode cuenta destino que elige el contador
     * @param amount            opcional: por omisión, todo lo pendiente
     * @param date              opcional: por omisión, la fecha del asiento de origen
     * @param description       glosa opcional
     */
    public record ReclassifyRequest(UUID sourceEntryId, String sourceAccountCode, String targetAccountCode,
            BigDecimal amount, LocalDate date, String description) {
    }

    public record ReverseRequest(LocalDate date) {
    }
}
