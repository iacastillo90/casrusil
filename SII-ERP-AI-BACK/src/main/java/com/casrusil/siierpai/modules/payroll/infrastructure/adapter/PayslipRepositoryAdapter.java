package com.casrusil.siierpai.modules.payroll.infrastructure.adapter;

import com.casrusil.siierpai.modules.payroll.domain.model.Payslip;
import com.casrusil.siierpai.modules.payroll.domain.port.PayslipRepositoryPort;
import com.casrusil.siierpai.modules.payroll.infrastructure.persistence.entity.PayslipEntity;
import com.casrusil.siierpai.modules.payroll.infrastructure.persistence.repository.PayslipJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class PayslipRepositoryAdapter implements PayslipRepositoryPort {

    private final PayslipJpaRepository jpaRepository;

    @Override
    public Payslip save(Payslip payslip) {
        PayslipEntity entity = mapToEntity(payslip);
        return mapToDomain(jpaRepository.save(entity));
    }

    @Override
    public List<Payslip> findByPeriodIdAndCompanyId(Long periodId, String companyId) {
        return jpaRepository.findByPeriodIdAndCompanyId(periodId, companyId).stream()
                .map(this::mapToDomain)
                .collect(Collectors.toList());
    }

    @Override
    public List<Payslip> findByEmployeeId(String employeeId) {
        try {
            UUID uuid = UUID.fromString(employeeId);
            return jpaRepository.findByEmployeeId(uuid).stream()
                    .map(this::mapToDomain)
                    .collect(Collectors.toList());
        } catch (IllegalArgumentException e) {
            return Collections.emptyList();
        }
    }
    
    private PayslipEntity mapToEntity(Payslip domain) {
        PayslipEntity entity = new PayslipEntity();
        entity.setId(domain.getId());
        entity.setCompanyId(domain.getCompanyId());
        entity.setEmployeeId(domain.getEmployeeId());
        entity.setPeriodId(domain.getPeriodId());
        entity.setBaseSalary(domain.getBaseSalary());
        entity.setGratification(domain.getGratification());
        entity.setTaxableIncome(domain.getTaxableIncome());
        entity.setNonTaxableIncome(domain.getNonTaxableIncome());
        entity.setAfpDiscount(domain.getAfpDiscount());
        entity.setHealthDiscount(domain.getHealthDiscount());
        entity.setUnemploymentInsurance(domain.getUnemploymentInsurance());
        entity.setSingleTax(domain.getSingleTax());
        entity.setTotalDiscounts(domain.getTotalDiscounts());
        entity.setNetSalary(domain.getNetSalary());
        entity.setWorkedDays(domain.getWorkedDays());
        entity.setOvertimeHours(domain.getOvertimeHours());
        entity.setOvertimePay(domain.getOvertimePay());
        entity.setOtherTaxableIncome(domain.getOtherTaxableIncome());
        entity.setMealAllowance(domain.getMealAllowance());
        entity.setTransportAllowance(domain.getTransportAllowance());
        entity.setFamilyAllowance(domain.getFamilyAllowance());
        entity.setFamilyAllowanceBracket(domain.getFamilyAllowanceBracket());
        entity.setAfpTaxableBase(domain.getAfpTaxableBase());
        entity.setAfcTaxableBase(domain.getAfcTaxableBase());
        entity.setHealthLegalDiscount(domain.getHealthLegalDiscount());
        entity.setTaxBase(domain.getTaxBase());
        entity.setEmployerAfc(domain.getEmployerAfc());
        entity.setEmployerSis(domain.getEmployerSis());
        entity.setEmployerAfpIndividual(domain.getEmployerAfpIndividual());
        entity.setEmployerLifeExpectancy(domain.getEmployerLifeExpectancy());
        entity.setEmployerProtectedReturn(domain.getEmployerProtectedReturn());
        return entity;
    }
    
    private Payslip mapToDomain(PayslipEntity entity) {
        return Payslip.builder()
                .id(entity.getId())
                .companyId(entity.getCompanyId())
                .employeeId(entity.getEmployeeId())
                .periodId(entity.getPeriodId())
                .baseSalary(entity.getBaseSalary())
                .gratification(entity.getGratification())
                .taxableIncome(entity.getTaxableIncome())
                .nonTaxableIncome(entity.getNonTaxableIncome())
                .afpDiscount(entity.getAfpDiscount())
                .healthDiscount(entity.getHealthDiscount())
                .unemploymentInsurance(entity.getUnemploymentInsurance())
                .singleTax(entity.getSingleTax())
                .totalDiscounts(entity.getTotalDiscounts())
                .netSalary(entity.getNetSalary())
                .workedDays(entity.getWorkedDays())
                .overtimeHours(entity.getOvertimeHours())
                .overtimePay(entity.getOvertimePay())
                .otherTaxableIncome(entity.getOtherTaxableIncome())
                .mealAllowance(entity.getMealAllowance())
                .transportAllowance(entity.getTransportAllowance())
                .familyAllowance(entity.getFamilyAllowance())
                .familyAllowanceBracket(entity.getFamilyAllowanceBracket())
                .afpTaxableBase(entity.getAfpTaxableBase())
                .afcTaxableBase(entity.getAfcTaxableBase())
                .healthLegalDiscount(entity.getHealthLegalDiscount())
                .taxBase(entity.getTaxBase())
                .employerAfc(entity.getEmployerAfc())
                .employerSis(entity.getEmployerSis())
                .employerAfpIndividual(entity.getEmployerAfpIndividual())
                .employerLifeExpectancy(entity.getEmployerLifeExpectancy())
                .employerProtectedReturn(entity.getEmployerProtectedReturn())
                .build();
    }
}
