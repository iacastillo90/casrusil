package com.casrusil.siierpai.modules.ai_assistant.domain;

import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolArgumentException;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolArguments;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolParameter;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ToolArgumentsTest {

    private static final List<ToolParameter> SCHEMA = List.of(
            ToolParameter.period("Mes.", true),
            ToolParameter.enumeration("transaction_type", "Tipo.", false, "SALE", "PURCHASE"),
            ToolParameter.integer("folio", "Folio.", false));

    @Test
    void aceptaArgumentosValidos() {
        ToolArguments a = ToolArguments.parse("{\"period\":\"2026-12\",\"transaction_type\":\"SALE\",\"folio\":101}",
                SCHEMA);
        assertEquals(YearMonth.of(2026, 12), a.period("period").orElseThrow());
        assertEquals(101L, a.integer("folio").orElseThrow());
    }

    @Test
    void rechazaParametroDesconocido() {
        assertThrows(ToolArgumentException.class,
                () -> ToolArguments.parse("{\"period\":\"2026-12\",\"companyId\":\"x\"}", SCHEMA));
    }

    @Test
    void rechazaTiposEnumPatronYObligatorios() {
        assertThrows(ToolArgumentException.class, () -> ToolArguments.parse("{\"period\":202612}", SCHEMA));
        assertThrows(ToolArgumentException.class, () -> ToolArguments.parse("{\"period\":\"2026-13\"}", SCHEMA));
        assertThrows(ToolArgumentException.class,
                () -> ToolArguments.parse("{\"period\":\"2026-12\",\"transaction_type\":\"ALL\"}", SCHEMA));
        assertThrows(ToolArgumentException.class,
                () -> ToolArguments.parse("{\"period\":\"2026-12\",\"folio\":\"abc\"}", SCHEMA));
        assertThrows(ToolArgumentException.class, () -> ToolArguments.parse("{}", SCHEMA));
        assertThrows(ToolArgumentException.class, () -> ToolArguments.parse("2026-12", SCHEMA));
        assertThrows(ToolArgumentException.class, () -> ToolArguments.parse("[]", SCHEMA));
    }

    @Test
    void nullEquivaleAAusente() {
        ToolArguments a = ToolArguments.parse("{\"period\":\"2026-12\",\"folio\":null}", SCHEMA);
        assertFalse(a.has("folio"));
    }
}
