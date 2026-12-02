package com.casrusil.siierpai.modules.accounting.infrastructure.adapter.in.rest.dto;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record AccountingEntryApiDto(
        String id,
        LocalDate entryDate,
        String description,
        List<Line> lines,
        String status,
        String referenceType,
        String referenceId,
        String type,
        String sourceDocumentId) {

    public static AccountingEntryApiDto from(AccountingEntry entry) {
        return new AccountingEntryApiDto(
                entry.getId().toString(),
                entry.getEntryDate(),
                entry.getDescription(),
                entry.getLines().stream()
                        .map(line -> new Line(line.accountCode(), line.accountName(), line.debit(), line.credit()))
                        .toList(),
                entry.getStatus(),
                entry.getReferenceType(),
                entry.getReferenceId(),
                entry.getType() != null ? entry.getType().name() : null,
                entry.getSourceDocumentId() != null ? entry.getSourceDocumentId().toString() : null);
    }

    public record Line(
            String accountCode,
            String accountName,
            BigDecimal debit,
            BigDecimal credit) {
    }
}
