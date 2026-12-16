package com.casrusil.siierpai.modules.invoicing.application.listener;

import com.casrusil.siierpai.modules.integration_sii.domain.event.DtesDownloadedEvent;
import com.casrusil.siierpai.modules.integration_sii.domain.model.RcvData;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.CreateInvoiceUseCase;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** Del RCV de compras la empresa es receptora; del de ventas, emisora. */
class DtesDownloadedListenerTest {

    private final DtesDownloadedListener listener = new DtesDownloadedListener(mock(CreateInvoiceUseCase.class),
            mock(CompanyRepository.class));
    private final CompanyId companyId = new CompanyId(UUID.randomUUID());
    private final RcvData data = new RcvData(33, 100L, "76111111-1", "Contraparte SpA", LocalDate.of(2026, 11, 5),
            new BigDecimal("119000"), new BigDecimal("100000"), new BigDecimal("19000"), "REGISTRO");

    @Test
    void elRegistroDeComprasQuedaComoCompraConLaEmpresaReceptora() {
        Invoice inv = listener.mapToInvoice(new DtesDownloadedEvent(companyId, List.of(data), true), data, "77000040-8");
        assertThat(inv.getTransactionType()).isEqualTo(TransactionType.PURCHASE);
        assertThat(inv.getIssuerRut()).isEqualTo("76111111-1");
        assertThat(inv.getReceiverRut()).isEqualTo("77000040-8");
        assertThat(inv.getOrigin()).isEqualTo(Invoice.ORIGIN_SII);
    }

    @Test
    void elRegistroDeVentasQuedaComoVentaConLaEmpresaEmisora() {
        Invoice inv = listener.mapToInvoice(new DtesDownloadedEvent(companyId, List.of(data), false), data, "77000040-8");
        assertThat(inv.getTransactionType()).isEqualTo(TransactionType.SALE);
        assertThat(inv.getIssuerRut()).isEqualTo("77000040-8");
        assertThat(inv.getReceiverRut()).isEqualTo("76111111-1");
    }
}
