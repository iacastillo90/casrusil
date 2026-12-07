package com.casrusil.siierpai.modules.ai_assistant.application.tools;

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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SearchInvoicesToolTest {

    private final CompanyId a = CompanyId.random();
    private SearchInvoicesTool tool;

    @BeforeEach
    void setUp() {
        SearchInvoicesUseCase useCase = mock(SearchInvoicesUseCase.class);
        when(useCase.getInvoicesByCompany(a)).thenReturn(AuditV4Dataset.invoicesA(a));
        tool = new SearchInvoicesTool(useCase);
    }

    @Test
    void filtraVentasDelMes() throws Exception {
        JsonNode out = run("{\"transaction_type\":\"SALE\",\"period\":\"2026-12\"}");
        assertEquals(5, out.get("count").asInt());
    }

    @Test
    void filtraComprasDelMes() throws Exception {
        assertEquals(3, run("{\"transaction_type\":\"PURCHASE\",\"period\":\"2026-12\"}").get("count").asInt());
    }

    @Test
    void buscaPorFolioYDevuelveIvaYContraparte() throws Exception {
        JsonNode inv = run("{\"folio\":104}").get("invoices").get(0);
        assertEquals(798000, inv.get("vat").asLong());
        assertEquals("Cliente Dos SpA", inv.get("counterparty").asText());
        assertEquals("78555555-4", inv.get("counterpartyRut").asText());
    }

    @Test
    void buscaPorContraparteEnCompras() throws Exception {
        JsonNode out = run("{\"counterparty\":\"proveedor sur\"}");
        assertEquals(3, out.get("count").asInt());
        assertEquals("79444444-7", out.get("invoices").get(0).get("counterpartyRut").asText());
    }

    @Test
    void sinResultadosLoDice() throws Exception {
        JsonNode out = run("{\"period\":\"2026-11\"}");
        assertEquals(0, out.get("count").asInt());
        assertEquals("No hay documentos que cumplan el filtro.", out.get("note").asText());
    }

    private JsonNode run(String json) throws Exception {
        ToolArguments args = ToolArguments.parse(json, tool.parameters());
        String out = ScopedValue.where(CompanyContext.COMPANY_ID, a).call(() -> tool.execute(args));
        return new ObjectMapper().readTree(out);
    }
}
