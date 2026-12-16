package com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.repository;

import com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.entity.InvoiceEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/**
 * Repositorio JPA para facturas.
 * 
 * <p>
 * Maneja el almacenamiento y recuperación de documentos tributarios.
 * Incluye consultas para búsqueda por folio, RUT emisor/receptor y fecha.
 * 
 * @since 1.0
 */
@Repository
public interface InvoiceJpaRepository extends JpaRepository<InvoiceEntity, UUID> {
        List<InvoiceEntity> findAllByCompanyId(UUID companyId);

        boolean existsByCompanyIdAndTypeCodeAndFolioAndIssuerRut(UUID companyId, Integer typeCode, Long folio,
                        String issuerRut);

        java.util.Optional<InvoiceEntity> findByCompanyIdAndTypeCodeAndFolioAndIssuerRut(UUID companyId,
                        Integer typeCode,
                        Long folio, String issuerRut);

        void deleteByCompanyIdAndDateBetween(UUID companyId, java.time.LocalDate start, java.time.LocalDate end);

        @org.springframework.data.jpa.repository.Query("select coalesce(max(i.folio), 0) from InvoiceEntity i where i.companyId = :companyId and i.typeCode = :typeCode")
        Long findMaxFolioByCompanyIdAndTypeCode(@org.springframework.data.repository.query.Param("companyId") UUID companyId,
                        @org.springframework.data.repository.query.Param("typeCode") Integer typeCode);
}
