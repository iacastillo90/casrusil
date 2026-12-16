package com.casrusil.siierpai.modules.inventory.application.listener;

import com.casrusil.siierpai.modules.inventory.application.service.InventoryUseCase;
import com.casrusil.siierpai.modules.inventory.domain.dto.StockMovementRequest;
import com.casrusil.siierpai.modules.inventory.domain.model.MovementType;
import com.casrusil.siierpai.modules.procurement.domain.event.PurchaseOrderReceivedEvent;
import com.casrusil.siierpai.modules.procurement.domain.model.PurchaseOrder;
import com.casrusil.siierpai.modules.procurement.domain.model.PurchaseOrderLine;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class PurchaseOrderStockListenerTest {

    private final CompanyId company = CompanyId.of(UUID.fromString("11111111-2222-3333-4444-555555555555"));

    private PurchaseOrder order() {
        return PurchaseOrder.create(company, "76086428-5", "Proveedor SpA", LocalDate.now().plusDays(5), List.of(
                new PurchaseOrderLine(UUID.randomUUID(), null, "Tornillos", new BigDecimal("100"),
                        new BigDecimal("50"), 7L),
                new PurchaseOrderLine(UUID.randomUUID(), null, "Flete", BigDecimal.ONE, new BigDecimal("20000"))));
    }

    @Test
    void soloLasLineasConProductoEntranABodegaAlCostoDeLaOrden() {
        InventoryUseCase inventory = mock(InventoryUseCase.class);

        new PurchaseOrderStockListener(inventory).onPurchaseOrderReceived(new PurchaseOrderReceivedEvent(order()));

        ArgumentCaptor<StockMovementRequest> captor = ArgumentCaptor.forClass(StockMovementRequest.class);
        verify(inventory, times(1)).registerMovement(eq(7L), captor.capture(), eq(company.value().toString()));
        assertThat(captor.getValue().getType()).isEqualTo(MovementType.IN);
        assertThat(captor.getValue().getQuantity()).isEqualByComparingTo("100");
        assertThat(captor.getValue().getUnitCost()).isEqualByComparingTo("50");
    }

    @Test
    void unaOrdenSoloSeRecibeDespuesDeEnviarlaYUnaVez() {
        PurchaseOrder po = order();
        assertThatThrownBy(po::markAsReceived).isInstanceOf(IllegalStateException.class);
        po.markAsSent();
        po.markAsReceived();
        assertThatThrownBy(po::markAsReceived).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void lineasConCantidadCeroSeRechazan() {
        assertThatThrownBy(() -> new PurchaseOrderLine(UUID.randomUUID(), null, "x", BigDecimal.ZERO, BigDecimal.TEN))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
