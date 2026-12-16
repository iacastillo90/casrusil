package com.casrusil.siierpai.modules.sso.infrastructure.security;

import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Decide si la petición actual viene del operador de la plataforma.
 *
 * <p>Los módulos de organizaciones, usuarios y roles globales ({@code /api/v1/organizations},
 * {@code /api/v1/users}, {@code /api/v1/roles}) no están separados por empresa. Como el registro
 * de empresas es público y quien registra una empresa queda como ADMIN, exigir solo
 * {@code hasRole('ADMIN')} permitía a cualquier cliente leer y modificar datos de todos los demás.
 *
 * <p>Solo los usuarios ADMIN de las empresas listadas en {@code app.platform.admin-company-ids}
 * (UUIDs separados por coma) pueden usar esos endpoints. Por defecto la lista está vacía y los
 * endpoints quedan cerrados.
 */
@Component("platformAccess")
public class PlatformAccess {

    private final Set<UUID> platformCompanies;

    public PlatformAccess(@Value("${app.platform.admin-company-ids:}") String companyIds) {
        this.platformCompanies = Arrays.stream(companyIds.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(UUID::fromString)
                .collect(Collectors.toUnmodifiableSet());
    }

    public boolean isPlatformCompany() {
        CompanyId current = CompanyContext.getCompanyId();
        return current != null && platformCompanies.contains(current.getValue());
    }
}
