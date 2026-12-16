package com.casrusil.siierpai.shared.infrastructure.context;

import com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;

import java.util.Optional;
import java.util.function.Function;

/**
 * Comprueba que un recurso buscado por id pertenece a la empresa de la petición.
 *
 * <p>Si el recurso no existe o es de otra empresa se lanza {@link ResourceNotFoundException}
 * (404), de modo que un cliente no pueda ni modificar ni confirmar la existencia de ids ajenos.
 */
public final class TenantGuard {

    private TenantGuard() {
    }

    public static <T> T requireOwned(Optional<T> found, Function<T, CompanyId> companyOf, String resource) {
        CompanyId current = CompanyContext.requireCompanyId();
        return found.filter(entity -> current.equals(companyOf.apply(entity)))
                .orElseThrow(() -> new ResourceNotFoundException(resource + " no encontrado"));
    }
}
