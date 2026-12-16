package com.casrusil.siierpai.modules.payroll.infrastructure.persistence.repository;

import com.casrusil.siierpai.modules.payroll.infrastructure.persistence.entity.PayslipEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface PayslipJpaRepository extends JpaRepository<PayslipEntity, Long> {
    List<PayslipEntity> findByPeriodIdAndCompanyId(Long periodId, String companyId);
    List<PayslipEntity> findByEmployeeId(UUID employeeId);

    java.util.Optional<PayslipEntity> findByIdAndCompanyId(Long id, String companyId);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("delete from PayslipEntity p where p.periodId = :periodId and p.companyId = :companyId")
    void deleteByPeriodIdAndCompanyId(@org.springframework.data.repository.query.Param("periodId") Long periodId,
            @org.springframework.data.repository.query.Param("companyId") String companyId);
}
