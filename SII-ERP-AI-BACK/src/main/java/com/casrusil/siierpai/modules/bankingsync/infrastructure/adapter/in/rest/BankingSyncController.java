package com.casrusil.siierpai.modules.bankingsync.infrastructure.adapter.in.rest;

import jakarta.validation.Valid;

import com.casrusil.siierpai.modules.bankingsync.domain.model.BankConnection;
import com.casrusil.siierpai.modules.bankingsync.domain.model.BankTransaction;
import com.casrusil.siierpai.modules.bankingsync.domain.port.in.BankingSyncUseCase;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/banking")
@PreAuthorize("hasAnyRole('ADMIN','TREASURER')")
public class BankingSyncController {

    private final BankingSyncUseCase useCase;

    public BankingSyncController(BankingSyncUseCase useCase) {
        this.useCase = useCase;
    }

    @GetMapping("/connections")
    public ResponseEntity<List<BankConnection>> getConnections() {
        CompanyId companyId = CompanyContext.requireCompanyId();
        return ResponseEntity.ok(useCase.getConnections(companyId));
    }

    @PostMapping("/connections")
    public ResponseEntity<BankConnection> connectBank(@Valid @RequestBody ConnectBankRequest request) {
        CompanyId companyId = CompanyContext.requireCompanyId();
        return ResponseEntity.ok(useCase.connectBank(companyId, request.bankName(), request.accountNumber()));
    }

    /**
     * Trae los movimientos reales de los bancos conectados. Sin bancos o sin el
     * proveedor configurado responde 422 con el motivo; nunca inventa movimientos.
     */
    @PostMapping("/sync")
    public ResponseEntity<BankingSyncUseCase.ImportResult> syncTransactions() {
        return ResponseEntity.ok(useCase.syncTransactions(CompanyContext.requireCompanyId()));
    }

    /**
     * Importa la cartola de una cuenta en CSV (columnas fecha, descripción y
     * monto, o cargo y abono). Reimportar el mismo archivo no duplica.
     */
    @PostMapping(value = "/transactions/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<BankingSyncUseCase.ImportResult> importStatement(
            @RequestParam("file") MultipartFile file,
            @RequestParam("bankName") String bankName,
            @RequestParam("accountNumber") String accountNumber) throws java.io.IOException {
        if (file.isEmpty()) {
            throw new UnprocessableEntityException("El archivo de la cartola está vacío");
        }
        if (file.getSize() > MAX_STATEMENT_BYTES) {
            throw new UnprocessableEntityException("La cartola supera 2 MB: divídela por mes");
        }
        return ResponseEntity.ok(useCase.importStatement(CompanyContext.requireCompanyId(), bankName,
                accountNumber, decode(file.getBytes())));
    }

    /** Asientos de la cuenta Banco con el mismo monto (±5 días) para conciliar este movimiento. */
    @GetMapping("/transactions/{id}/matches")
    public ResponseEntity<List<BankingSyncUseCase.MatchCandidate>> findMatches(@PathVariable UUID id) {
        return ResponseEntity.ok(useCase.findMatches(id));
    }

    private static final long MAX_STATEMENT_BYTES = 2L * 1024 * 1024;

    /** UTF-8 si es válido; si no, Windows-1252 (Excel en español guarda así). */
    private static String decode(byte[] bytes) {
        var decoder = java.nio.charset.StandardCharsets.UTF_8.newDecoder();
        try {
            return decoder.decode(java.nio.ByteBuffer.wrap(bytes)).toString();
        } catch (java.nio.charset.CharacterCodingException e) {
            return new String(bytes, java.nio.charset.Charset.forName("windows-1252"));
        }
    }

    @GetMapping("/transactions")
    public ResponseEntity<List<BankTransaction>> getTransactions() {
        CompanyId companyId = CompanyContext.requireCompanyId();
        return ResponseEntity.ok(useCase.getTransactions(companyId));
    }

    /** Concilia el movimiento; el cuerpo opcional {"accountingEntryId": "..."} lo enlaza a un asiento. */
    @PostMapping("/transactions/{id}/reconcile")
    public ResponseEntity<Void> reconcileTransaction(@PathVariable UUID id,
            @RequestBody(required = false) ReconcileRequest request) {
        useCase.reconcileTransaction(id, request != null ? request.accountingEntryId() : null);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/transactions/{id}/ignore")
    public ResponseEntity<Void> ignoreTransaction(@PathVariable UUID id) {
        useCase.ignoreTransaction(id);
        return ResponseEntity.ok().build();
    }

    public record ConnectBankRequest(String bankName, String accountNumber) {}

    public record ReconcileRequest(UUID accountingEntryId) {}
}
