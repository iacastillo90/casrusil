package com.casrusil.siierpai.modules.payroll.domain.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

/** Vincula un empleado con un usuario del sistema (B15). */
public record LinkEmployeeUserRequest(@NotNull(message = "El usuario es obligatorio") UUID userId) {
}
