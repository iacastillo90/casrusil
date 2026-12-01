package com.casrusil.siierpai.modules.financial_shield.domain.port.out;

import java.util.Optional;

public interface GreenSupplierRepository {
    /** C7 / P6: solo proveedores verdes registrados por la empresa. */
    Optional<String> findGreenAlternativeByCategory(com.casrusil.siierpai.shared.domain.valueobject.CompanyId companyId,
            String category);
}
