package com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.adapter;

import com.casrusil.siierpai.modules.accounting.application.service.InvoiceDueDatePolicy;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceLine;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.entity.InvoiceEntity;
import com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.repository.InvoiceJpaRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.entity.InvoiceItemEntity;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Adaptador de persistencia para facturas.
 * 
 * <p>
 * Implementa {@link InvoiceRepository} para gestionar el ciclo de vida
 * de los documentos tributarios en la base de datos.
 * 
 * @see InvoiceRepository
 * @since 1.0
 */
@Component
@org.springframework.context.annotation.Primary
public class InvoiceJpaAdapter implements InvoiceRepository {

    private final InvoiceJpaRepository invoiceJpaRepository;
    private final InvoiceDueDatePolicy dueDatePolicy;

    public InvoiceJpaAdapter(InvoiceJpaRepository invoiceJpaRepository, InvoiceDueDatePolicy dueDatePolicy) {
        this.invoiceJpaRepository = invoiceJpaRepository;
        this.dueDatePolicy = dueDatePolicy;
    }

    /**
     * Guarda la factura. B33: si no trae vencimiento (o su fuente), se asigna aquí con
     * {@link InvoiceDueDatePolicy}, el único punto por el que pasan todas las facturas
     * (emitidas, importadas del RCV, de compra, POS y sincronizadas).
     */
    @Override
    public Invoice save(Invoice invoice) {
        InvoiceEntity entity = toEntity(dueDatePolicy.assign(invoice));
        InvoiceEntity savedEntity = invoiceJpaRepository.save(entity);
        return toDomain(savedEntity);
    }

    @Override
    public Optional<Invoice> findById(UUID id) {
        return invoiceJpaRepository.findById(id).map(this::toDomain);
    }

    @Override
    public List<Invoice> findByCompanyId(CompanyId companyId) {
        return invoiceJpaRepository.findAllByCompanyId(companyId.value())
                .stream()
                .map(this::toDomain)
                .collect(Collectors.toList());
    }

    @Override
    public boolean existsByCompanyIdAndTypeCodeAndFolioAndIssuerRut(CompanyId companyId, Integer typeCode, Long folio,
            String issuerRut) {
        return invoiceJpaRepository.existsByCompanyIdAndTypeCodeAndFolioAndIssuerRut(companyId.value(), typeCode, folio,
                issuerRut);
    }

    @Override
    public boolean existsByCompanyIdAndOrigin(CompanyId companyId, String origin) {
        return invoiceJpaRepository.existsByCompanyIdAndOrigin(companyId.value(), origin);
    }

    @Override
    public Optional<Invoice> findByCompanyIdAndTypeCodeAndFolio(CompanyId companyId, Integer typeCode, Long folio) {
        return invoiceJpaRepository.findByCompanyIdAndTypeCodeAndFolio(companyId.value(), typeCode, folio)
                .map(this::toDomain);
    }

    @Override
    public Optional<Invoice> findFirstByCompanyIdAndTypeCodeAndFolio(CompanyId companyId, Integer typeCode, Long folio) {
        return invoiceJpaRepository.findFirstByCompanyIdAndTypeCodeAndFolio(companyId.value(), typeCode, folio)
                .map(this::toDomain);
    }

    @Override
    public void deleteInPeriod(CompanyId companyId, java.time.LocalDate start, java.time.LocalDate end) {
        invoiceJpaRepository.deleteByCompanyIdAndDateBetween(companyId.value(), start, end);
    }

    @Override
    public Optional<Long> findMaxFolioInRange(CompanyId companyId, int typeCode, long fromFolio, long toFolio) {
        return Optional.ofNullable(invoiceJpaRepository.findMaxFolioInRange(companyId.value(), typeCode, fromFolio,
                toFolio));
    }

    @Override
    public java.util.List<Invoice> findByDteStatus(String dteStatus) {
        return invoiceJpaRepository.findByDteStatus(dteStatus).stream()
                .map(this::toDomain)
                .toList();
    }

    private InvoiceEntity toEntity(Invoice invoice) {
        InvoiceEntity entity = new InvoiceEntity(
                invoice.getId(),
                invoice.getCompanyId().value(),
                invoice.getType().getCode(),
                invoice.getFolio(),
                invoice.getIssuerRut(),
                invoice.getReceiverRut(),
                invoice.getBusinessName(),
                invoice.getDate(),
                invoice.getDueDate(),
                invoice.getNetAmount(),
                invoice.getTaxAmount(),
                invoice.getTotalAmount(),
                invoice.getFixedAssetAmount(),
                invoice.getCommonUseVatAmount(),
                invoice.getOrigin(),
                invoice.getTransactionType(),
                invoice.getStatus());

        entity.setReceiverName(invoice.getReceiverName());
        entity.setDueDateSource(invoice.getDueDateSource());
        entity.setSiiStatusAttempts(invoice.getSiiStatusAttempts());
        entity.setDteStatus(invoice.getDteStatus());
        entity.setSiiTrackId(invoice.getSiiTrackId());
        entity.setSentAt(invoice.getSentAt());

        if (invoice.getItems() != null) {
            for (InvoiceLine line : invoice.getItems()) {
                InvoiceItemEntity itemEntity = new InvoiceItemEntity(
                        line.lineNumber(),
                        line.itemName(),
                        line.itemCode(),
                        line.quantity(),
                        line.price(),
                        line.amount(),
                        line.unit());
                entity.addItem(itemEntity);
            }
        }
        return entity;
    }

    private Invoice toDomain(InvoiceEntity entity) {
        List<InvoiceLine> items = Collections.emptyList();
        if (entity.getItems() != null) {
            items = entity.getItems().stream()
                    .map(item -> new InvoiceLine(
                            item.getLineNumber(),
                            item.getItemName(),
                            item.getItemCode(),
                            item.getQuantity(),
                            item.getPrice(),
                            item.getAmount(),
                            item.getUnit()))
                    .collect(Collectors.toList());
        }

        Invoice invoice = new Invoice(
                entity.getId(),
                new CompanyId(entity.getCompanyId()),
                InvoiceType.fromCode(entity.getTypeCode()),
                entity.getFolio(),
                entity.getIssuerRut(),
                entity.getReceiverRut(),
                entity.getBusinessName(),
                entity.getDate(),
                entity.getDueDate(), // B33: sin copiar la emisión; la política resuelve los nulos
                entity.getNetAmount(),
                entity.getTaxAmount(),
                entity.getTotalAmount(),
                entity.getFixedAssetAmount(),
                entity.getCommonUseVatAmount(),
                entity.getOrigin(),
                entity.getTransactionType(),
                entity.getStatus() != null ? entity.getStatus()
                        : com.casrusil.siierpai.modules.invoicing.domain.model.PaymentStatus.PENDING, // Fallback
                items,
                "CLP",
                entity.getReceiverName());
        invoice.applySiiStatus(entity.getDteStatus(), entity.getSiiTrackId(), entity.getSentAt());
        invoice.applySiiStatusAttempts(entity.getSiiStatusAttempts() != null ? entity.getSiiStatusAttempts() : 0);
        invoice.applyDueDateSource(entity.getDueDateSource());
        return invoice;
    }

    @Override
    public java.util.List<com.casrusil.siierpai.modules.invoicing.domain.model.Invoice> findByCompanyIdAndDateBetween(
            com.casrusil.siierpai.shared.domain.valueobject.CompanyId companyId,
            LocalDate start,
            LocalDate end) {
        return invoiceJpaRepository.findAll().stream()
            .filter(e -> e.getCompanyId() != null
                && e.getCompanyId().equals(companyId.value())
                && e.getDate() != null
                && !e.getDate().isBefore(start)
                && !e.getDate().isAfter(end))
            .map(this::toDomain)
            .toList();
    }

    @Override
    public List<Invoice> findRecentByCompanyId(CompanyId companyId, int limit) {
        int pageSize = Math.max(1, limit);
        return invoiceJpaRepository
                .findByCompanyIdOrderByDateDesc(companyId.value(),
                        org.springframework.data.domain.PageRequest.of(0, pageSize))
                .stream()
                .map(this::toDomain)
                .toList();
    }

}