package com.casrusil.siierpai.modules.ai_assistant.application.tools;

import com.casrusil.siierpai.modules.ai_assistant.domain.model.Tool;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolArguments;
import com.casrusil.siierpai.modules.inventory.domain.dto.ProductResponse;
import com.casrusil.siierpai.modules.inventory.application.service.InventoryUseCase;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Stock por producto y valorización (stock × costo promedio). */
@Component
public class GetInventoryStatusTool implements Tool {

    private final InventoryUseCase inventoryUseCase;

    public GetInventoryStatusTool(InventoryUseCase inventoryUseCase) {
        this.inventoryUseCase = inventoryUseCase;
    }

    @Override
    public String name() {
        return "get_inventory_status";
    }

    @Override
    public String description() {
        return "Productos de la empresa con SKU, stock actual, stock mínimo, costo promedio y valorización "
                + "(stock × costo promedio), más la valorización total del inventario.";
    }

    @Override
    public Set<String> allowedRoles() {
        return ToolRoles.INVENTORY;
    }

    @Override
    public String execute(ToolArguments args) {
        List<ProductResponse> products = inventoryUseCase
                .getAllProducts(CompanyContext.requireCompanyId().value().toString());
        BigDecimal totalValue = BigDecimal.ZERO;
        List<Map<String, Object>> rows = new java.util.ArrayList<>();
        for (ProductResponse p : products) {
            BigDecimal stock = p.getCurrentStock() == null ? BigDecimal.ZERO : p.getCurrentStock();
            BigDecimal cost = p.getAverageCost() == null ? BigDecimal.ZERO : p.getAverageCost();
            BigDecimal value = stock.multiply(cost);
            totalValue = totalValue.add(value);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("sku", p.getSku());
            row.put("name", p.getName());
            row.put("stock", stock.stripTrailingZeros().toPlainString());
            row.put("minStock", p.getMinStock() == null ? null : p.getMinStock().stripTrailingZeros().toPlainString());
            row.put("averageCost", ToolJson.clp(cost));
            row.put("value", ToolJson.clp(value));
            row.put("belowMinimum", p.getMinStock() != null && stock.compareTo(p.getMinStock()) < 0);
            rows.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("productCount", products.size());
        out.put("totalValue", ToolJson.clp(totalValue));
        out.put("products", rows);
        if (products.isEmpty()) {
            out.put("note", "No hay productos registrados.");
        }
        return ToolJson.write(out);
    }
}
