package com.casrusil.siierpai.modules.accounting.infrastructure.web;

import com.casrusil.siierpai.modules.accounting.domain.service.TrialBalanceService;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/** Balance tributario de ocho columnas entre dos fechas (por defecto, el año en curso hasta hoy). */
@RestController
@RequestMapping("/api/v1/accounting/trial-balance")
@PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT')")
public class TrialBalanceController {

    private final TrialBalanceService service;

    public TrialBalanceController(TrialBalanceService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<TrialBalanceService.TrialBalance> get(@RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        LocalDate end = to == null || to.isBlank() ? LocalDate.now(java.time.ZoneId.of("America/Santiago"))
                : LocalDate.parse(to);
        LocalDate start = from == null || from.isBlank() ? end.withDayOfYear(1) : LocalDate.parse(from);
        return ResponseEntity.ok(service.generate(CompanyContext.requireCompanyId(), start, end));
    }
}
