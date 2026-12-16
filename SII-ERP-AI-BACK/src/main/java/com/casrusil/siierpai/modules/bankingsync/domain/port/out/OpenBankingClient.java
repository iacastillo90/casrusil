package com.casrusil.siierpai.modules.bankingsync.domain.port.out;

import com.casrusil.siierpai.modules.bankingsync.domain.model.BankTransaction;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;

import java.util.List;

public interface OpenBankingClient {
    List<BankTransaction> fetchTransactions(CompanyId companyId, String bankName, String accountNumber);

    /** false cuando falta la credencial del proveedor y no se puede sincronizar. */
    default boolean isConfigured() {
        return true;
    }
}
