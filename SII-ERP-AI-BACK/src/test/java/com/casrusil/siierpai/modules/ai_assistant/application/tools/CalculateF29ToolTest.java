package com.casrusil.siierpai.modules.ai_assistant.application.tools;

import com.casrusil.siierpai.modules.accounting.domain.model.F29Report;
import com.casrusil.siierpai.modules.accounting.domain.service.F29CalculatorService;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolArgumentException;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolArguments;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CalculateF29ToolTest {

    @Test
    void devuelveElF29DeLaAuditoriaV4() throws Exception {
        CompanyId a = CompanyId.random();
        F29CalculatorService service = mock(F29CalculatorService.class);
        YearMonth dic = YearMonth.of(2026, 12);
        F29Report report = new F29Report(dic, bd(8_830_000), bd(0), bd(3_800_000), bd(0), bd(1_677_700),
                bd(722_000), null, null, bd(22_875), null,
                List.of(new F29Report.F29Line("538", "IVA débito", bd(1_677_700)),
                        new F29Report.F29Line("089", "IVA a pagar", bd(955_700))),
                List.of());
        when(service.calculateF29(a, dic)).thenReturn(report);
        CalculateF29Tool tool = new CalculateF29Tool(service);

        ToolArguments args = ToolArguments.parse("{\"period\":\"2026-12\"}", tool.parameters());
        JsonNode out = new ObjectMapper()
                .readTree(ScopedValue.where(CompanyContext.COMPANY_ID, a).call(() -> tool.execute(args)));

        assertEquals(1_677_700, out.get("vatDebit").asLong());
        assertEquals(722_000, out.get("vatCredit").asLong());
        assertEquals(955_700, out.get("vatPayable").asLong());
        assertEquals(22_875, out.get("feeWithholding").asLong());
        assertEquals(978_575, out.get("totalPayable").asLong());
        assertEquals("089", out.get("lines").get(1).get("code").asText());
    }

    @Test
    void rechazaPeriodoMalFormado() {
        CalculateF29Tool tool = new CalculateF29Tool(mock(F29CalculatorService.class));
        assertThrows(ToolArgumentException.class,
                () -> ToolArguments.parse("{\"period\":\"diciembre\"}", tool.parameters()));
        assertThrows(ToolArgumentException.class, () -> ToolArguments.parse("{}", tool.parameters()));
    }

    private static BigDecimal bd(long v) {
        return BigDecimal.valueOf(v);
    }
}
