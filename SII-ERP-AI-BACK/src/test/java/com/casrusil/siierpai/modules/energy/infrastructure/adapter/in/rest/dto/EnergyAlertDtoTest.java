package com.casrusil.siierpai.modules.energy.infrastructure.adapter.in.rest.dto;

import com.casrusil.siierpai.modules.energy.domain.model.monitoring.Alert;
import com.casrusil.siierpai.modules.energy.domain.model.monitoring.AlertId;
import com.casrusil.siierpai.modules.energy.domain.model.monitoring.AlertSeverity;
import com.casrusil.siierpai.modules.energy.domain.model.monitoring.AlertType;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Antes, formatear createdAt (LocalDateTime) con ISO_INSTANT lanzaba y /energy/alerts daba 500. */
class EnergyAlertDtoTest {

    @Test
    void timestampEsUnInstanteIso() {
        LocalDateTime created = LocalDateTime.of(2026, 11, 30, 14, 5, 0);
        Alert alert = Alert.builder().id(AlertId.of(UUID.randomUUID())).type(AlertType.STATION_OFFLINE)
                .severity(AlertSeverity.WARNING).title("t").message("m").createdAt(created).build();

        EnergyAlertDto dto = EnergyAlertDto.from(alert);

        assertEquals(created.atZone(ZoneId.systemDefault()).toInstant(), Instant.parse(dto.timestamp()));
    }
}
