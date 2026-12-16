package com.casrusil.siierpai.modules.crm.domain.model;

import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QuoteTest {

    private Quote quote(LocalDate expiration) {
        return Quote.create(CompanyId.of(UUID.randomUUID()), null, "76086428-5", "Cliente", expiration, List.of());
    }

    @Test
    void seAceptaUnaSolaVezYNoVencida() {
        Quote q = quote(LocalDate.now().plusDays(10));
        q.markAsAccepted();
        assertThat(q.getStatus()).isEqualTo("ACCEPTED");
        assertThatThrownBy(q::markAsAccepted).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(q::markAsRejected).isInstanceOf(IllegalStateException.class);

        assertThatThrownBy(() -> quote(LocalDate.now().minusDays(1)).markAsAccepted())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("venció");
    }
}
