package com.casrusil.siierpai.modules.ai_assistant.application.tools;

import com.casrusil.siierpai.modules.ai_assistant.domain.model.Tool;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolArguments;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolParameter;
import com.casrusil.siierpai.modules.treasury.application.service.CashManagementService;
import com.casrusil.siierpai.modules.treasury.domain.model.CashTransaction;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Registra un movimiento de caja. Es una herramienta de ESCRITURA: el asistente solo
 * la propone; se ejecuta cuando el usuario la aprueba.
 */
@Component
public class RegisterCashMovementTool implements Tool {

    private final CashManagementService cashManagementService;

    public RegisterCashMovementTool(CashManagementService cashManagementService) {
        this.cashManagementService = cashManagementService;
    }

    @Override
    public String name() {
        return "register_cash_movement";
    }

    @Override
    public String description() {
        return "Propone registrar un movimiento de caja (entrada positiva, salida negativa). NO se registra hasta que "
                + "el usuario lo apruebe en pantalla. Úsala solo si el usuario pide registrar un movimiento.";
    }

    @Override
    public List<ToolParameter> parameters() {
        return List.of(
                ToolParameter.date("date", "Fecha del movimiento.", true),
                ToolParameter.string("description", "Glosa del movimiento.", true),
                ToolParameter.integer("amount", "Monto en pesos: positivo = entrada, negativo = salida.", true));
    }

    @Override
    public Set<String> allowedRoles() {
        return ToolRoles.TREASURY;
    }

    @Override
    public boolean writes() {
        return true;
    }

    @Override
    public String describeAction(ToolArguments args) {
        long amount = args.integer("amount").orElseThrow();
        String formatted = NumberFormat.getIntegerInstance(Locale.forLanguageTag("es-CL")).format(Math.abs(amount));
        return String.format("Registrar %s de caja por $%s el %s: \"%s\"",
                amount >= 0 ? "una entrada" : "una salida", formatted,
                args.string("date").orElseThrow(), args.string("description").orElseThrow());
    }

    @Override
    public String execute(ToolArguments args) {
        long amount = args.integer("amount").orElseThrow();
        if (amount == 0) {
            throw new IllegalArgumentException("El monto no puede ser 0");
        }
        CashTransaction tx = CashTransaction.create(CompanyContext.requireCompanyId(),
                LocalDate.parse(args.string("date").orElseThrow()), args.string("description").orElseThrow(),
                BigDecimal.valueOf(amount), "asistente-ia", null, "CLP", BigDecimal.ONE);
        cashManagementService.recordCashTransaction(tx);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "REGISTRADO");
        out.put("date", tx.getDate());
        out.put("amount", amount);
        return ToolJson.write(out);
    }
}
