package com.casrusil.siierpai.modules.ai_assistant.application.tools;

import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolArgumentException;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolArguments;
import com.casrusil.siierpai.modules.ai_assistant.support.AuditV4Dataset;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.SearchInvoicesUseCase;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Valores esperados de la auditoría v4 (diciembre 2026, empresa A). */
class GetInvoiceTotalsToolTest {

    private final CompanyId a = CompanyId.random();
    private GetInvoiceTotalsTool tool;

    @BeforeEach
    void setUp() {
        SearchInvoicesUseCase useCase = mock(SearchInvoicesUseCase.class);
        when(useCase.getInvoicesByCompany(a)).thenReturn(AuditV4Dataset.invoicesA(a));
        tool = new GetInvoiceTotalsTool(useCase);
    }

    @Test
    void ventasDeDiciembre_noSumanCompras() throws Exception {
        JsonNode out = run("SALE");
        assertEquals(5, out.get("documentCount").asInt());
        assertEquals(8_830_000, out.get("netTotal").asLong());
        assertEquals(1_677_700, out.get("vatDebit").asLong());
        assertEquals(10_507_700, out.get("grossTotal").asLong());
        // Mayor cliente por total: Cliente Dos 5.414.500 > Cliente Uno 5.093.200
        assertEquals("Cliente Dos SpA", out.get("byCounterparty").get(0).get("name").asText());
        assertEquals(5_414_500, out.get("byCounterparty").get(0).get("total").asLong());
        assertEquals(5_093_200, out.get("byCounterparty").get(1).get("total").asLong());
    }

    @Test
    void comprasDeDiciembre() throws Exception {
        JsonNode out = run("PURCHASE");
        assertEquals(3, out.get("documentCount").asInt());
        assertEquals(3_800_000, out.get("netTotal").asLong());
        assertEquals(722_000, out.get("vatCredit").asLong());
        assertEquals(4_522_000, out.get("grossTotal").asLong());
    }

    @Test
    void elTipoDeTransaccionEsObligatorio() {
        assertThrows(ToolArgumentException.class,
                () -> ToolArguments.parse("{\"period\":\"2026-12\"}", tool.parameters()));
    }

    private JsonNode run(String type) throws Exception {
        ToolArguments args = ToolArguments.parse(
                "{\"period\":\"2026-12\",\"transaction_type\":\"" + type + "\"}", tool.parameters());
        return new ObjectMapper().readTree(
                ScopedValue.where(CompanyContext.COMPANY_ID, a).call(() -> tool.execute(args)));
    }
}
