package com.casrusil.siierpai.modules.sso.application.service;

import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CompanyVerificationGuardTest {

    private final CompanyRepository repository = mock(CompanyRepository.class);

    @Test
    void bloqueaHastaQueLaEmpresaEsteVerificada() {
        Company company = Company.register("76123456-0", "Casrusil SpA", "admin@casrusil.cl");
        when(repository.findById(company.getId())).thenReturn(Optional.of(company));
        var guard = new CompanyVerificationGuard(repository, true);

        var error = assertThrows(IllegalStateException.class,
                () -> guard.requireVerified(company.getId(), "subir el certificado digital"));
        assertTrue(error.getMessage().contains("subir el certificado digital"));

        company.verify(null);
        assertDoesNotThrow(() -> guard.requireVerified(company.getId(), "subir el certificado digital"));
    }

    @Test
    void sinExigenciaNoConsultaLaBase() {
        var guard = new CompanyVerificationGuard(repository, false);
        guard.requireVerified(Company.create("76123456-0", "X", "a@x.cl").getId(), "firmar");
        verifyNoInteractions(repository);
    }
}
