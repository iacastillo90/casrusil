package com.casrusil.siierpai.modules.sso.domain.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class CompanyVerificationTest {

    @Test
    void elRegistroQuedaPendienteConLaDeclaracionDeFacultades() {
        Company company = Company.register("76123456-0", "Casrusil SpA", "admin@casrusil.cl");
        assertEquals(CompanyVerificationStatus.PENDING, company.getVerificationStatus());
        assertFalse(company.isVerified());
        assertNotNull(company.getAuthorityDeclaredAt());
    }

    @Test
    void verificarYRechazar() {
        Company company = Company.register("76123456-0", "Casrusil SpA", "admin@casrusil.cl");
        assertThrows(IllegalArgumentException.class, () -> company.rejectVerification(" "));

        company.rejectVerification("El correo no corresponde a la empresa");
        assertEquals(CompanyVerificationStatus.REJECTED, company.getVerificationStatus());
        assertFalse(company.isVerified());

        company.verify("Representante legal confirmado por teléfono");
        assertTrue(company.isVerified());
        assertNotNull(company.getVerifiedAt());
    }

    @Test
    void elInicioDeActividadesNoPuedeSerFuturo() {
        Company company = Company.create("76123456-0", "Casrusil SpA", "admin@casrusil.cl");
        assertThrows(IllegalArgumentException.class,
                () -> company.updateActivityStartDate(LocalDate.now().plusDays(2)));
        company.updateActivityStartDate(LocalDate.of(2026, 12, 1));
        assertEquals(LocalDate.of(2026, 12, 1), company.getActivityStartDate());
    }
}
