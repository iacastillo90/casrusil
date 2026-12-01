package com.casrusil.siierpai.modules.sso.infrastructure.persistence.adapter;

import com.casrusil.siierpai.modules.sso.domain.model.User;
import com.casrusil.siierpai.modules.sso.domain.port.out.UserRepository;
import com.casrusil.siierpai.modules.sso.domain.model.CompanyMembership;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyMembershipRepository;
import com.casrusil.siierpai.modules.sso.infrastructure.persistence.entity.SsoUserEntity;
import com.casrusil.siierpai.modules.sso.infrastructure.persistence.repository.SsoUserJpaRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;

/**
 * Adaptador de persistencia para usuarios.
 * 
 * <p>
 * Implementa {@link UserRepository} para el acceso a datos de usuarios y roles.
 * 
 * @since 1.0
 */
@Component
public class UserJpaAdapter implements UserRepository {

    private final SsoUserJpaRepository jpaRepository;
    private final CompanyMembershipRepository membershipRepository;

    public UserJpaAdapter(SsoUserJpaRepository jpaRepository, CompanyMembershipRepository membershipRepository) {
        this.jpaRepository = jpaRepository;
        this.membershipRepository = membershipRepository;
    }

    /**
     * Guarda el usuario y, si todavía no tiene membresía en su empresa por defecto, la crea
     * con su rol (P6). Así todo alta de usuario (registro, alta por un administrador,
     * invitación) deja al usuario con al menos una membresía, igual que el backfill de la
     * migración para los usuarios existentes. Una membresía que ya existe no se toca: el rol
     * por empresa se cambia en la membresía, no aquí.
     */
    @Override
    public User save(User user) {
        SsoUserEntity entity = toEntity(user);
        SsoUserEntity savedEntity = jpaRepository.save(entity);
        User saved = toDomain(savedEntity);
        if (membershipRepository.findByUserIdAndCompanyId(saved.getId(), saved.getCompanyId()).isEmpty()) {
            CompanyMembership home = CompanyMembership.create(saved.getId(), saved.getCompanyId(), saved.getRole());
            if (!saved.isActive()) {
                home.deactivate();
            }
            membershipRepository.save(home);
        }
        return saved;
    }

    @Override
    public Optional<User> findById(UserId id) {
        return jpaRepository.findById(id.getValue()).map(this::toDomain);
    }

    @Override
    public Optional<User> findByEmail(String email) {
        return jpaRepository.findByEmail(email).map(this::toDomain);
    }

    /**
     * Usuarios con membresía (activa o no) en la empresa. Antes filtraba todos los usuarios
     * en memoria por {@code users.company_id}; ahora sale de las membresías (P6).
     */
    @Override
    public java.util.List<User> findAllByCompanyId(CompanyId companyId) {
        java.util.List<java.util.UUID> userIds = membershipRepository.findByCompanyId(companyId).stream()
                .map(m -> m.getUserId().getValue())
                .toList();
        return jpaRepository.findAllById(userIds).stream()
                .map(this::toDomain)
                .collect(java.util.stream.Collectors.toList());
    }

    private SsoUserEntity toEntity(User user) {
        return new SsoUserEntity(
                user.getId().getValue(),
                user.getEmail(),
                user.getFullName(),
                user.getPasswordHash(),
                user.getRole(),
                user.getCompanyId().getValue(),
                user.isActive(),
                user.getCreatedAt(),
                user.getPreferences());
    }

    private User toDomain(SsoUserEntity entity) {
        return new User(
                new UserId(entity.getId()),
                entity.getEmail(),
                entity.getFullName(),
                entity.getPasswordHash(),
                entity.getRole(),
                new CompanyId(entity.getCompanyId()),
                entity.isActive(),
                entity.getCreatedAt(),
                entity.getPreferences());
    }
}
