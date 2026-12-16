package com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.out.persistence.repository;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.out.persistence.entity.CafEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

public interface CafJpaRepository extends JpaRepository<CafEntity, UUID> {
    Optional<CafEntity> findTopByCompanyIdOrderByInitialFolioDesc(String companyId);

    java.util.List<CafEntity> findByCompanyId(String companyId);

    /** CAF de la empresa bloqueados para asignar folios sin que dos ventas tomen el mismo. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select c from CafEntity c where c.companyId = :companyId order by c.initialFolio")
    java.util.List<CafEntity> lockByCompanyId(@org.springframework.data.repository.query.Param("companyId") String companyId);
}