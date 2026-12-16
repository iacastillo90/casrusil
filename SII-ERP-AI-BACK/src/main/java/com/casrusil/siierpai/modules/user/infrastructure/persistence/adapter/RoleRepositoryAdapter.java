package com.casrusil.siierpai.modules.user.infrastructure.persistence.adapter;

import com.casrusil.siierpai.modules.user.domain.model.*;
import com.casrusil.siierpai.modules.user.domain.port.out.RoleRepository;
import com.casrusil.siierpai.modules.user.infrastructure.persistence.entity.RoleEntity;
import com.casrusil.siierpai.modules.user.infrastructure.persistence.repository.RoleJpaRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Optional;
import java.util.stream.Collectors;

@Component
public class RoleRepositoryAdapter implements RoleRepository {

    private static final Logger log = LoggerFactory.getLogger(RoleRepositoryAdapter.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<List<Permission>> PERMISSIONS = new TypeReference<>() {
    };

    private final RoleJpaRepository jpaRepository;

    public RoleRepositoryAdapter(RoleJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    public Role save(Role role) {
        RoleEntity entity = new RoleEntity();
        entity.setId(role.getId().value());
        entity.setOrganizationId(role.getOrganizationId() != null ? role.getOrganizationId().value() : null);
        entity.setName(role.getName());
        entity.setDescription(role.getDescription());
        entity.setSystemRole(role.isSystemRole());
        entity.setPermissions(writePermissions(role.getPermissions()));
        entity.setCreatedAt(role.getCreatedAt());
        entity.setUpdatedAt(role.getUpdatedAt());
        
        RoleEntity saved = jpaRepository.save(entity);
        return mapToDomain(saved);
    }

    @Override
    public Optional<Role> findById(RoleId id) {
        return jpaRepository.findById(id.value()).map(this::mapToDomain);
    }

    @Override
    public List<Role> findAll() {
        return jpaRepository.findAll().stream().map(this::mapToDomain).collect(Collectors.toList());
    }

    @Override
    public List<Role> findSystemRoles() {
        return jpaRepository.findAllSystemRoles().stream().map(this::mapToDomain).collect(Collectors.toList());
    }

    @Override
    public List<Role> findByOrganizationId(OrganizationId organizationId) {
        return jpaRepository.findByOrganizationId(organizationId.value()).stream().map(this::mapToDomain).collect(Collectors.toList());
    }

    private Role mapToDomain(RoleEntity entity) {
        return Role.builder()
                .id(RoleId.of(entity.getId()))
                .organizationId(entity.getOrganizationId() != null ? OrganizationId.of(entity.getOrganizationId()) : null)
                .name(entity.getName())
                .description(entity.getDescription())
                .systemRole(entity.isSystemRole())
                .permissions(readPermissions(entity))
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }

    /** Guarda los permisos como JSON en la columna {@code permissions}. */
    static String writePermissions(Set<Permission> permissions) {
        if (permissions == null || permissions.isEmpty()) {
            return "[]";
        }
        try {
            return JSON.writeValueAsString(permissions);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("No se pudieron guardar los permisos del rol", e);
        }
    }

    private static Set<Permission> readPermissions(RoleEntity entity) {
        String json = entity.getPermissions();
        if (json == null || json.isBlank()) {
            return new HashSet<>();
        }
        try {
            return new HashSet<>(JSON.readValue(json, PERMISSIONS));
        } catch (JsonProcessingException | IllegalArgumentException e) {
            // Un permiso ilegible no debe dar acceso: se ignora y queda registrado.
            log.warn("Permisos ilegibles en el rol {}: {}", entity.getId(), e.getMessage());
            return new HashSet<>();
        }
    }
}
