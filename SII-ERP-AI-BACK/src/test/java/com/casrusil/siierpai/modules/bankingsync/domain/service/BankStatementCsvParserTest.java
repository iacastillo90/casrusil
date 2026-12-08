package com.casrusil.siierpai.modules.bankingsync.domain.service;

import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BankStatementCsvParserTest {

    @Test
    void montoConSignoYFormatoChileno() {
        List<BankStatementCsvParser.Row> rows = BankStatementCsvParser.parse("""
                fecha,glosa,monto,id
                2026-12-01,"Pago proveedor, factura 5001",-1.234.567,OP-9
                05/12/2026,Abono,"1.500,50",
                """);
        assertEquals(2, rows.size());
        assertEquals(LocalDate.of(2026, 12, 1), rows.get(0).date());
        assertEquals("Pago proveedor, factura 5001", rows.get(0).description());
        assertEquals(0, new BigDecimal("-1234567").compareTo(rows.get(0).amount()));
        assertEquals("OP-9", rows.get(0).transactionId());
        assertEquals(0, new BigDecimal("1500.50").compareTo(rows.get(1).amount()));
        assertTrue(rows.get(1).transactionId().startsWith("csv-"));
    }

    @Test
    void cargoYAbonoEnColumnasSeparadasConTildes() {
        List<BankStatementCsvParser.Row> rows = BankStatementCsvParser.parse("""
                Fecha;Descripción;Cargo;Abono
                01-12-2026;Comisión;3.990;
                01-12-2026;Comisión;3.990;
                """);
        assertEquals(0, new BigDecimal("-3990").compareTo(rows.get(0).amount()));
        // Dos movimientos idénticos el mismo día son distintos (orden de aparición).
        assertNotEquals(rows.get(0).transactionId(), rows.get(1).transactionId());
    }

    @Test
    void erroresSeInformanPorLinea() {
        var ex = assertThrows(UnprocessableEntityException.class, () -> BankStatementCsvParser.parse("""
                fecha;descripcion;monto
                31-02-2026;x;100
                01-12-2026;y;abc
                """));
        assertTrue(ex.getMessage().contains("línea 2"), ex.getMessage());
        assertTrue(ex.getMessage().contains("línea 3"), ex.getMessage());
        assertThrows(UnprocessableEntityException.class, () -> BankStatementCsvParser.parse("descripcion;monto\nx;1"));
    }
}
