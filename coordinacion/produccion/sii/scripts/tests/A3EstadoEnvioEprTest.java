package com.casrusil.siierpai.modules.integration_sii.domain.service;

import com.casrusil.siierpai.modules.integration_sii.domain.model.SiiDteQueryResult;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * A3 / SII-04. Según el manual "Consulta de estado de envío" (sii.cl/factura_electronica/estado_envio.pdf,
 * v1.10, 3.3) EPR significa "Envío Procesado", no "aceptado": el detalle de aceptados/rechazados/reparos
 * viene aparte. Con la configuración por defecto (sii.estado.aceptados=EPR,DOK) un envío procesado cuyo
 * DTE fue rechazado se marca ACEPTADO. Rojo hoy.
 */
class A3EstadoEnvioEprTest {

    @Test
    void envioProcesadoConDocumentoRechazadoNoEsAceptado() {
        SiiDteStatusMapper mapper = new SiiDteStatusMapper("EPR,DOK", "", "RCT,RFT,RSC,RCI,RCH,RFR,RTC,RCO,FAU");
        String raw = "<SII:RESPUESTA xmlns:SII=\"http://www.sii.cl/XMLSchema\"><SII:RESP_HDR><ESTADO>EPR</ESTADO>"
                + "<GLOSA>Envio Procesado</GLOSA></SII:RESP_HDR><SII:RESP_BODY><INFORMADOS>1</INFORMADOS>"
                + "<ACEPTADOS>0</ACEPTADOS><RECHAZADOS>1</RECHAZADOS><REPAROS>0</REPAROS></SII:RESP_BODY></SII:RESPUESTA>";
        SiiDteQueryResult result = new SiiDteQueryResult("EPR", "Envio Procesado", null, null, raw);
        assertNotEquals(SiiDteStatusMapper.SiiDocumentStatus.ACEPTADO, mapper.map(result),
                "Un envío EPR con RECHAZADOS=1 no puede marcar el DTE como ACEPTADO");
    }
}
