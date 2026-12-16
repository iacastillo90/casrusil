package com.casrusil.siierpai.modules.invoicing.domain.model;

import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InvoiceDraftTest {

    private static InvoiceDraft draft() {
        return InvoiceDraft.fromSource(new CompanyId(UUID.randomUUID()), InvoiceDraft.SOURCE_QUOTE, UUID.randomUUID(),
                "76086428-5", "Cliente SpA",
                List.of(new InvoiceDraft.Line("Servicio", new BigDecimal("3"), new BigDecimal("10000")),
                        new InvoiceDraft.Line("Insumo", new BigDecimal("1.5"), new BigDecimal("333"))));
    }

    @Test
    void calculaNetoIvaYTotalAlPeso() {
        InvoiceDraft d = draft();
        // 30.000 + 500 (499,5 redondeado) = 30.500; IVA 5.795; total 36.295.
        assertThat(d.netAmount()).isEqualByComparingTo("30500");
        assertThat(d.taxAmount()).isEqualByComparingTo("5795");
        assertThat(d.totalAmount()).isEqualByComparingTo("36295");
        assertThat(d.getStatus()).isEqualTo(InvoiceDraft.Status.DRAFT);
    }

    @Test
    void soloSeEditaMientrasSigaEnBorrador() {
        InvoiceDraft d = draft();
        d.update("76086428-5", "Cliente Editado SpA",
                List.of(new InvoiceDraft.Line("Servicio", BigDecimal.ONE, new BigDecimal("1000"))));
        assertThat(d.totalAmount()).isEqualByComparingTo("1190");

        d.discard();
        assertThatThrownBy(() -> d.update("1-9", "X",
                List.of(new InvoiceDraft.Line("Y", BigDecimal.ONE, BigDecimal.ONE))))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(d::markIssued).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void exigeLineasValidas() {
        assertThatThrownBy(() -> InvoiceDraft.fromSource(new CompanyId(UUID.randomUUID()), "QUOTE", null, "1-9",
                "X", List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InvoiceDraft.Line("X", BigDecimal.ZERO, BigDecimal.ONE))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
