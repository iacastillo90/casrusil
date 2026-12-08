package com.casrusil.siierpai.modules.integration_chile_data.application;

import com.casrusil.siierpai.modules.integration_chile_data.domain.port.out.EconomicIndicatorStore;
import com.casrusil.siierpai.modules.integration_chile_data.domain.port.out.EconomicIndicatorsSource;

import java.time.Clock;
import java.time.Duration;

/** Acceso de tests al constructor con reloj del servicio. */
public final class EconomicIndicatorsServiceTestAccess {

    private EconomicIndicatorsServiceTestAccess() {
    }

    public static EconomicIndicatorsService create(EconomicIndicatorsSource source, EconomicIndicatorStore store,
            Duration refresh, Duration retryAfterFailure, Clock clock) {
        return new EconomicIndicatorsService(source, store, refresh, retryAfterFailure, clock);
    }
}
