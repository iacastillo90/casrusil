package com.casrusil.siierpai.modules.bankingsync.application.service;

import com.casrusil.siierpai.modules.bankingsync.domain.model.BankConnection;
import com.casrusil.siierpai.modules.bankingsync.domain.model.BankTransaction;
import com.casrusil.siierpai.modules.bankingsync.domain.port.out.BankConnectionRepository;
import com.casrusil.siierpai.modules.bankingsync.domain.port.out.BankTransactionRepository;
import com.casrusil.siierpai.modules.bankingsync.domain.port.out.OpenBankingClient;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class BankingSyncServiceImplTest {

    private final BankConnectionRepository connections = mock(BankConnectionRepository.class);
    private final BankTransactionRepository transactions = mock(BankTransactionRepository.class);
    private final OpenBankingClient client = mock(OpenBankingClient.class);
    private final BankingSyncServiceImpl service = new BankingSyncServiceImpl(connections, transactions, client);
    private final CompanyId company = new CompanyId(UUID.randomUUID());

    private BankTransaction tx(String externalId) {
        return BankTransaction.create(company, "Banco", "123", externalId, LocalDateTime.now(), "Movimiento",
                new BigDecimal("1000"));
    }

    @Test
    void sinProveedorConfiguradoNoInventaMovimientos() {
        when(client.isConfigured()).thenReturn(false);

        assertThrows(IllegalStateException.class, () -> service.syncTransactions(company));
        verify(transactions, never()).save(any());
    }

    @Test
    void guardaLosMovimientosDelProveedorSinDuplicarLosYaImportados() {
        when(client.isConfigured()).thenReturn(true);
        when(connections.findByCompanyId(company)).thenReturn(List.of(BankConnection.create(company, "Banco", "123")));
        when(transactions.findByCompanyId(company)).thenReturn(List.of(tx("mov-1")));
        when(client.fetchTransactions(company, "Banco", "123")).thenReturn(List.of(tx("mov-1"), tx("mov-2")));

        service.syncTransactions(company);

        verify(transactions, times(1)).save(argThat(t -> "mov-2".equals(t.getTransactionId())));
        verify(transactions, never()).save(argThat(t -> "mov-1".equals(t.getTransactionId())));
    }
}
