package com.casrusil.siierpai.modules.procurement.application.service;

import com.casrusil.siierpai.modules.procurement.domain.model.PurchaseOrder;
import com.casrusil.siierpai.modules.procurement.domain.model.PurchaseOrderLine;
import com.casrusil.siierpai.modules.procurement.domain.port.in.PurchaseOrderUseCase;
import com.casrusil.siierpai.modules.procurement.domain.port.out.PurchaseOrderRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
public class PurchaseOrderServiceImpl implements PurchaseOrderUseCase {

    private final PurchaseOrderRepository purchaseOrderRepository;
    private final org.springframework.context.ApplicationEventPublisher eventPublisher;

    public PurchaseOrderServiceImpl(PurchaseOrderRepository purchaseOrderRepository,
            org.springframework.context.ApplicationEventPublisher eventPublisher) {
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.eventPublisher = eventPublisher;
    }

    @Override
    @Transactional
    public PurchaseOrder createPurchaseOrder(CompanyId companyId, String supplierRut, String supplierName,
                                             LocalDate expectedDeliveryDate, List<PurchaseOrderLine> lines) {
        PurchaseOrder po = PurchaseOrder.create(companyId, supplierRut, supplierName, expectedDeliveryDate, lines);
        return purchaseOrderRepository.save(po);
    }

    @Override
    public PurchaseOrder getPurchaseOrder(UUID id) {
        return com.casrusil.siierpai.shared.infrastructure.context.TenantGuard.requireOwned(purchaseOrderRepository.findById(id),
                PurchaseOrder::getCompanyId, "Orden de compra");
    }

    @Override
    public List<PurchaseOrder> getPurchaseOrdersByCompany(CompanyId companyId) {
        return purchaseOrderRepository.findByCompanyId(companyId);
    }

    @Override
    @Transactional
    public PurchaseOrder markAsSent(UUID id) {
        PurchaseOrder po = getPurchaseOrder(id);
        po.markAsSent();
        return purchaseOrderRepository.save(po);
    }

    @Override
    @Transactional
    public PurchaseOrder markAsReceived(UUID id) {
        PurchaseOrder po = getPurchaseOrder(id);
        po.markAsReceived();
        PurchaseOrder saved = purchaseOrderRepository.save(po);
        // Inventario registra la entrada a bodega dentro de esta misma transacción: si un producto no
        // existe, la recepción se revierte. La cuenta por pagar NO nace aquí sino de la factura del
        // proveedor (RCV), que ya genera su asiento; contabilizarla también aquí la duplicaría.
        eventPublisher.publishEvent(new com.casrusil.siierpai.modules.procurement.domain.event.PurchaseOrderReceivedEvent(saved));
        return saved;
    }
}
