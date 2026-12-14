package com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.out.rest;

import com.casrusil.siierpai.modules.integration_sii.domain.exception.SiiUploadRejectedException;
import com.casrusil.siierpai.shared.domain.exception.ErrorCodes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Respuesta RECEPCIONDTE del upload (manual SII "Envío de DTE", sección 2.1).
 */
class SiiUploadClientResponseTest {

    @Test
    void statusCeroDevuelveElTrackId() {
        String body = "<RECEPCIONDTE><RUTSENDER>12345678-5</RUTSENDER><STATUS>0</STATUS>"
                + "<TRACKID>0123456789</TRACKID></RECEPCIONDTE>";
        assertEquals("0123456789", SiiUploadClient.extractTrackId(body));
    }

    @Test
    void status1EsFirmanteNoAutorizadoConMensajeEnEspanol() {
        var ex = assertThrows(SiiUploadRejectedException.class,
                () -> SiiUploadClient.extractTrackId("<RECEPCIONDTE><STATUS>1</STATUS></RECEPCIONDTE>"));

        assertEquals(ErrorCodes.SII_SENDER_NOT_AUTHORIZED, ex.getErrorCode());
        assertEquals("1", ex.getSiiStatus());
        assertTrue(ex.getMessage().contains("firmante del certificado no está autorizado"), ex.getMessage());
    }

    @Test
    void status6EsEmpresaNoAutorizada() {
        var ex = assertThrows(SiiUploadRejectedException.class,
                () -> SiiUploadClient.extractTrackId("<RECEPCIONDTE><STATUS>6</STATUS></RECEPCIONDTE>"));
        assertEquals(ErrorCodes.SII_COMPANY_NOT_AUTHORIZED, ex.getErrorCode());
    }

    @Test
    void otrosStatusYRespuestaSinTrackIdSonRechazoGenerico() {
        var firma = assertThrows(SiiUploadRejectedException.class,
                () -> SiiUploadClient.extractTrackId("<RECEPCIONDTE><STATUS>8</STATUS></RECEPCIONDTE>"));
        var vacia = assertThrows(SiiUploadRejectedException.class,
                () -> SiiUploadClient.extractTrackId("<html>error</html>"));

        assertEquals(ErrorCodes.SII_UPLOAD_REJECTED, firma.getErrorCode());
        assertTrue(firma.getMessage().contains("firma"), firma.getMessage());
        assertEquals(ErrorCodes.SII_UPLOAD_REJECTED, vacia.getErrorCode());
    }
}
