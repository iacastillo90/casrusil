package com.casrusil.siierpai.modules.accounting.infrastructure.seed;

import com.casrusil.siierpai.modules.accounting.domain.model.Account;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountConstants;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Cada código que usa el sistema para sus asientos automáticos tiene que existir en el plan que
 * se siembra a cada empresa: AccountingEntryService rechaza asientos con cuentas inexistentes.
 */
class ChileanChartOfAccountsSeederTest {

    @Test
    void elPlanSembradoIncluyeTodasLasCuentasQueUsaElSistema() throws Exception {
        AccountRepository repository = mock(AccountRepository.class);
        when(repository.findByCode(any(), any())).thenReturn(Optional.empty());

        ChileanChartOfAccountsSeeder.seedAccountsForCompany(CompanyId.random(), repository);

        ArgumentCaptor<Account> captor = ArgumentCaptor.forClass(Account.class);
        verify(repository, atLeastOnce()).saveAndFlush(captor.capture());
        Set<String> seeded = captor.getAllValues().stream().map(Account::getCode).collect(Collectors.toSet());

        for (Field field : AccountConstants.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getType() == String.class) {
                String code = (String) field.get(null);
                assertTrue(seeded.contains(code),
                        "AccountConstants." + field.getName() + " (" + code + ") no está en el plan sembrado");
                assertTrue(code.matches("\\d+"), "código con formato inválido: " + code);
            }
        }
    }

    @Test
    void siOtroProcesoCreoLaCuentaAlMismoTiempoNoFalla() {
        AccountRepository repository = mock(AccountRepository.class);
        when(repository.findByCode(any(), any())).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any()))
                .thenThrow(new org.springframework.dao.DataIntegrityViolationException("uq_accounts_company_code"));

        org.junit.jupiter.api.Assertions.assertDoesNotThrow(
                () -> ChileanChartOfAccountsSeeder.seedAccountsForCompany(CompanyId.random(), repository));
    }
}
