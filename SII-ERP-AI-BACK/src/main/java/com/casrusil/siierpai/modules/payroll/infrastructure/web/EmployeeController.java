package com.casrusil.siierpai.modules.payroll.infrastructure.web;

import com.casrusil.siierpai.modules.payroll.application.service.EmployeeManagementService;
import com.casrusil.siierpai.modules.payroll.domain.dto.EmployeeDetailResponse;
import com.casrusil.siierpai.modules.payroll.domain.dto.EmployeeRequest;
import com.casrusil.siierpai.modules.payroll.domain.dto.LinkEmployeeUserRequest;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Alta y edición de empleados y vínculo con usuarios (B15).
 *
 * <p>El listado sigue en {@code GET /api/v1/payroll/employees} ({@link PayrollController}).
 * Gestión: ADMIN y HR, como el resto de remuneraciones. La ficha propia
 * ({@code /employee/me}) usa los mismos roles que {@code /employee/payslips}.</p>
 */
@RestController
@RequestMapping("/api/v1/payroll")
@PreAuthorize("hasAnyRole('ADMIN','HR')")
public class EmployeeController {

    private final EmployeeManagementService service;

    public EmployeeController(EmployeeManagementService service) {
        this.service = service;
    }

    @PostMapping("/employees")
    public ResponseEntity<EmployeeDetailResponse> create(@Valid @RequestBody EmployeeRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(company(), request));
    }

    @GetMapping("/employees/{id}")
    public ResponseEntity<EmployeeDetailResponse> get(@PathVariable Long id) {
        return ResponseEntity.ok(service.get(company(), id));
    }

    @PutMapping("/employees/{id}")
    public ResponseEntity<EmployeeDetailResponse> update(@PathVariable Long id,
            @Valid @RequestBody EmployeeRequest request) {
        return ResponseEntity.ok(service.update(company(), id, request));
    }

    @PutMapping("/employees/{id}/user")
    public ResponseEntity<EmployeeDetailResponse> linkUser(@PathVariable Long id,
            @Valid @RequestBody LinkEmployeeUserRequest request) {
        return ResponseEntity.ok(service.linkUser(company(), id, request.userId()));
    }

    @DeleteMapping("/employees/{id}/user")
    public ResponseEntity<EmployeeDetailResponse> unlinkUser(@PathVariable Long id) {
        return ResponseEntity.ok(service.unlinkUser(company(), id));
    }

    /** Ficha del empleado vinculado al usuario autenticado (404 si no está vinculado). */
    @GetMapping("/employee/me")
    @PreAuthorize("hasAnyRole('ADMIN','HR','USER')")
    public ResponseEntity<EmployeeDetailResponse> mine() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof UserId userId)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(service.mine(company(), userId.value()));
    }

    private static CompanyId company() {
        return CompanyContext.requireCompanyId();
    }
}
