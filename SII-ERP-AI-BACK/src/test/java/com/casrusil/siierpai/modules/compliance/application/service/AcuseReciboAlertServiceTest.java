package com.casrusil.siierpai.modules.compliance.application.service;

import com.casrusil.siierpai.modules.accounting.domain.model.AnomalyWarning;
import com.casrusil.siierpai.modules.compliance.application.port.out.ClaimablePurchaseQuery;
import com.casrusil.siierpai.modules.compliance.application.port.out.ClaimablePurchaseQuery.ClaimablePurchase;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * B27: las alertas de acuse de recibo salen de las facturas recibidas de la empresa, no de un texto fijo.
 * V5-02: el servicio pide a la base solo la ventana de emisión que puede dar alerta hoy. Los filtros
 * de compra, tipo y pago los prueba {@code ClaimablePurchaseJdbcQueryIntegrationTest}.
 */
class AcuseReciboAlertServiceTest {

    private final ClaimablePurchaseQuery query = mock(ClaimablePurchaseQuery.class);
    private final CompanyId company = CompanyId.random();

    private AcuseReciboAlertService serviceAt(String today) {
        Clock clock = Clock.fixed(LocalDate.parse(today).atStartOfDay(ZoneId.systemDefault()).toInstant(),
                ZoneId.systemDefault());
        return new AcuseReciboAlertService(query, clock);
    }

    @Test
    void empresaSinComprasEnPlazoNoTieneAlertas() {
        when(query.findUnpaidClaimablePurchases(any(), any(), any())).thenReturn(List.of());

        // Ningún texto inventado ("Folio #7743", "Computación Spa") para una empresa sin datos.
        assertThat(serviceAt("2026-12-08").getPendingAlerts(company)).isEmpty();
    }

    @Test
    void pideSoloLaVentanaDeEmisionQuePuedeDarAlertaHoy() {
        when(query.findUnpaidClaimablePurchases(any(), any(), any())).thenReturn(List.of());

        serviceAt("2026-12-08").getPendingAlerts(company);

        // Quedan 0 días si se emitió el 30-11 y 3 días si se emitió el 03-12.
        verify(query).findUnpaidClaimablePurchases(company, LocalDate.parse("2026-11-30"),
                LocalDate.parse("2026-12-03"));
    }

    @Test
    void alertaConLosDatosDeLaFacturaYSeveridadSegunDiasRestantes() {
        when(query.findUnpaidClaimablePurchases(any(), any(), any())).thenReturn(List.of(
                // emitida el 30-11: vence hoy 08-12 → crítica
                new ClaimablePurchase(46, 4990, "79555555-5", null, LocalDate.parse("2026-11-30")),
                // emitida el 01-12: plazo vence el 09-12 → mañana → crítica
                new ClaimablePurchase(33, 5001, "79444444-7", "Proveedor Sur SA", LocalDate.parse("2026-12-01")),
                // emitida el 03-12: vence el 11-12 → en 3 días → advertencia
                new ClaimablePurchase(34, 5002, "79444444-7", " ", LocalDate.parse("2026-12-03"))));

        List<AnomalyWarning> alerts = serviceAt("2026-12-08").getPendingAlerts(company);

        assertThat(alerts).extracting(AnomalyWarning::code).containsOnly("ACUSE_RECIBO_VENCE");
        assertThat(alerts).extracting(AnomalyWarning::severity).containsExactly(
                AnomalyWarning.Severity.CRITICAL, AnomalyWarning.Severity.CRITICAL, AnomalyWarning.Severity.WARNING);
        assertThat(alerts.get(0).message()).isEqualTo("Factura de Compra folio 4990 de 79555555-5, emitida el "
                + "30-11-2026: el plazo para reclamarla vence hoy (08-12-2026). Después queda aceptada (Ley 19.983).");
        assertThat(alerts.get(1).message())
                .contains("Factura Electrónica folio 5001", "Proveedor Sur SA (79444444-7)", "mañana", "09-12-2026");
        assertThat(alerts.get(2).message()).contains("Factura Exenta folio 5002 de 79444444-7,", "en 3 días",
                "11-12-2026");
    }
}
