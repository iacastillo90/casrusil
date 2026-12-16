package com.casrusil.siierpai.modules.accounting.application.listener;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryService;
import com.casrusil.siierpai.shared.domain.event.StockMovedEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InventoryCostOfSalesListenerTest {

    private static final String COMPANY = "11111111-2222-3333-4444-555555555555";

    @Mock private AccountingEntryService accountingEntryService;
    @Mock private AccountingEntryRepository accountingEntryRepository;
    @Mock private AccountRepository accountRepository;

    private InventoryCostOfSalesListener listener() {
        return new InventoryCostOfSalesListener(accountingEntryService, accountingEntryRepository, accountRepository);
    }

    private StockMovedEvent event(String type, String total) {
        return new StockMovedEvent(COMPANY, 3L, type, new BigDecimal("3"), new BigDecimal("1166.6667"),
                new BigDecimal(total), LocalDateTime.of(2026, 12, 5, 9, 0), 42L, "GD-9", "Harina");
    }

    @Test
    void laSalidaCargaCostoDeVentasYAbonaMercaderiasAlPeso() {
        when(accountRepository.findByCode(any(), any())).thenReturn(Optional.empty());

        listener().handle(event("OUT", "3500.0001"));

        ArgumentCaptor<AccountingEntry> captor = ArgumentCaptor.forClass(AccountingEntry.class);
        verify(accountingEntryService).recordEntry(captor.capture());
        AccountingEntry entry = captor.getValue();
        assertThat(entry.getEntryDate()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(entry.getReferenceType()).isEqualTo("INVENTORY_COGS");
        assertThat(entry.getReferenceId()).isEqualTo("42");
        assertThat(entry.getLines()).anySatisfy(l -> {
            assertThat(l.accountCode()).isEqualTo("510101");
            assertThat(l.debit()).isEqualByComparingTo("3500");
        });
        assertThat(entry.getLines()).anySatisfy(l -> {
            assertThat(l.accountCode()).isEqualTo("110301");
            assertThat(l.credit()).isEqualByComparingTo("3500");
        });
    }

    @Test
    void lasEntradasNoGeneranCostoDeVentas() {
        listener().handle(event("IN", "3500"));
        verifyNoInteractions(accountingEntryService, accountingEntryRepository);
    }

    @Test
    void noContabilizaDosVecesElMismoMovimiento() {
        when(accountingEntryRepository.existsByReference(any(), eq("INVENTORY_COGS"), eq("42"))).thenReturn(true);
        listener().handle(event("OUT", "3500"));
        verifyNoInteractions(accountingEntryService);
    }

    @Test
    void sinCostoPromedioNoHayAsiento() {
        listener().handle(event("OUT", "0"));
        verifyNoInteractions(accountingEntryService);
    }
}
