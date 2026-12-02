package com.casrusil.siierpai.modules.sso.infrastructure.persistence.adapter;

import com.casrusil.siierpai.modules.sso.domain.model.CompanyMembership;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyMembershipRepository;
import com.casrusil.siierpai.modules.sso.infrastructure.persistence.entity.CompanyMembershipEntity;
import com.casrusil.siierpai.modules.sso.infrastructure.persistence.repository.CompanyMembershipJpaRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Component
public class CompanyMembershipJpaAdapter implements CompanyMembershipRepository {

    private final CompanyMembershipJpaRepository jpaRepository;

    public CompanyMembershipJpaAdapter(CompanyMembershipJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    public CompanyMembership save(CompanyMembership membership) {
        return toDomain(jpaRepository.save(toEntity(membership)));
    }

    @Override
    public Optional<CompanyMembership> findById(UUID id) {
        return jpaRepository.findById(id).map(CompanyMembershipJpaAdapter::toDomain);
    }

    @Override
    public Optional<CompanyMembership> findByUserIdAndCompanyId(UserId userId, CompanyId companyId) {
        return jpaRepository.findByUserIdAndCompanyId(userId.getValue(), companyId.getValue())
                .map(CompanyMembershipJpaAdapter::toDomain);
    }

    @Override
    public List<CompanyMembership> findByUserId(UserId userId) {
        return jpaRepository.findByUserIdOrderByCreatedAtAsc(userId.getValue()).stream()
                .map(CompanyMembershipJpaAdapter::toDomain)
                .toList();
    }

    @Override
    public Optional<com.casrusil.siierpai.modules.sso.domain.model.UserRole> findEffectiveRole(UserId userId,
            CompanyId companyId) {
        return jpaRepository.findEffectiveRole(userId.getValue(), companyId.getValue())
                .map(com.casrusil.siierpai.modules.sso.domain.model.UserRole::valueOf);
    }

    @Override
    public List<CompanyMembership> findByCompanyId(CompanyId companyId) {
        return jpaRepository.findByCompanyIdOrderByCreatedAtAsc(companyId.getValue()).stream()
                .map(CompanyMembershipJpaAdapter::toDomain)
                .toList();
    }

    private static CompanyMembershipEntity toEntity(CompanyMembership m) {
        return new CompanyMembershipEntity(m.getId(), m.getUserId().getValue(), m.getCompanyId().getValue(),
                m.getRole(), m.isActive(), m.getCreatedAt());
    }

    private static CompanyMembership toDomain(CompanyMembershipEntity e) {
        return new CompanyMembership(e.getId(), new UserId(e.getUserId()), new CompanyId(e.getCompanyId()),
                e.getRole(), e.isActive(), e.getCreatedAt());
    }
}
