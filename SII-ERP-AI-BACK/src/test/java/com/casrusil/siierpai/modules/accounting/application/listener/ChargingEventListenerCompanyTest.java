package com.casrusil.siierpai.modules.accounting.application.listener;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryService;
import com.casrusil.siierpai.modules.accounting.infrastructure.persistence.entity.FailedChargingEventEntity;
import com.casrusil.siierpai.modules.accounting.infrastructure.persistence.repository.FailedChargingEventJpaRepository;
import com.casrusil.siierpai.modules.energy.application.service.pricing.DynamicPricingService;
import com.casrusil.siierpai.modules.energy.domain.event.ChargingSessionCompletedEvent;
import com.casrusil.siierpai.modules.energy.domain.model.ConnectorId;
import com.casrusil.siierpai.modules.energy.domain.model.EnergyMeasurement;
import com.casrusil.siierpai.modules.energy.domain.model.OcppIdentifier;
import com.casrusil.siierpai.modules.energy.domain.model.SessionId;
import com.casrusil.siierpai.modules.energy.domain.model.StationId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * C7 / P6: el asiento de una carga va a la empresa dueña de la estación, no a una
 * empresa fija; sin empresa, el evento va a la Dead Letter Queue.
 */
class ChargingEventListenerCompanyTest {

    private final AccountingEntryService accountingEntryService = mock(AccountingEntryService.class);
    private final DynamicPricingService pricingService = mock(DynamicPricingService.class);
    private final FailedChargingEventJpaRepository dlq = mock(FailedChargingEventJpaRepository.class);
    private ChargingEventListener listener;

    @BeforeEach
    void setUp() {
        listener = new ChargingEventListener(accountingEntryService, pricingService, dlq);
        ReflectionTestUtils.setField(listener, "revenueAccount", "4.1.02.001");
        ReflectionTestUtils.setField(listener, "receivablesAccount", "1.1.05.002");
        ReflectionTestUtils.setField(listener, "energyCostAccount", "5.1.02.001");
        ReflectionTestUtils.setField(listener, "pricePerKwh", new BigDecimal("150"));
        ReflectionTestUtils.setField(listener, "costPerKwh", new BigDecimal("80"));
        when(pricingService.calculatePrice(any(), any(), any(), any())).thenReturn(new BigDecimal("1500"));
    }

    @Test
    void asientoVaALaEmpresaDeLaSesion() {
        UUID company = UUID.randomUUID();

        listener.handleChargingSessionCompleted(event(company));

        ArgumentCaptor<AccountingEntry> entry = ArgumentCaptor.forClass(AccountingEntry.class);
        verify(accountingEntryService).recordEntry(entry.capture());
        assertEquals(company, entry.getValue().getCompanyId().getValue());
        verify(dlq, never()).save(any());
    }

    @Test
    void sinEmpresa_noSeContabilizaYVaALaDlq() {
        listener.handleChargingSessionCompleted(event(null));

        verify(accountingEntryService, never()).recordEntry(any());
        verify(dlq).save(any(FailedChargingEventEntity.class));
    }

    /** D11: sin costo del kWh del contrato no se inventa uno; el evento va a la DLQ. */
    @Test
    void sinCostoDelKwh_noSeContabilizaYVaALaDlq() {
        ReflectionTestUtils.setField(listener, "costPerKwh", null);

        listener.handleChargingSessionCompleted(event(UUID.randomUUID()));

        verify(accountingEntryService, never()).recordEntry(any());
        ArgumentCaptor<FailedChargingEventEntity> failed = ArgumentCaptor.forClass(FailedChargingEventEntity.class);
        verify(dlq).save(failed.capture());
    }

    /** D11: si el precio dinámico falla y no hay precio configurado, no se usa uno fijo. */
    @Test
    void sinPrecioDinamicoNiConfigurado_noSeContabilizaYVaALaDlq() {
        ReflectionTestUtils.setField(listener, "pricePerKwh", null);
        when(pricingService.calculatePrice(any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("sin regla"));

        listener.handleChargingSessionCompleted(event(UUID.randomUUID()));

        verify(accountingEntryService, never()).recordEntry(any());
        verify(dlq).save(any(FailedChargingEventEntity.class));
    }

    /** Con precio configurado y sin regla dinámica, el ingreso usa ese precio y el costo el del contrato. */
    @Test
    void precioConfigurado_seUsaComoRespaldo() {
        when(pricingService.calculatePrice(any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("sin regla"));

        listener.handleChargingSessionCompleted(event(UUID.randomUUID()));

        ArgumentCaptor<AccountingEntry> entry = ArgumentCaptor.forClass(AccountingEntry.class);
        verify(accountingEntryService).recordEntry(entry.capture());
        // 10 kWh × 150 = 1.500 de ingreso; 10 kWh × 80 = 800 de costo: debe = haber = 2.300.
        BigDecimal debit = entry.getValue().getLines().stream()
                .map(l -> l.debit()).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, new BigDecimal("2300").compareTo(debit));
        verify(dlq, never()).save(any());
    }

    private static ChargingSessionCompletedEvent event(UUID company) {
        LocalDateTime start = LocalDateTime.now().minusHours(1);
        return new ChargingSessionCompletedEvent(SessionId.generate(), StationId.generate(),
                OcppIdentifier.of("OCPP-P6"), ConnectorId.of(1), UUID.randomUUID(), company,
                EnergyMeasurement.of(BigDecimal.ZERO, start), EnergyMeasurement.of(BigDecimal.TEN, start.plusHours(1)),
                BigDecimal.TEN, Duration.ofHours(1), "OK");
    }
}
