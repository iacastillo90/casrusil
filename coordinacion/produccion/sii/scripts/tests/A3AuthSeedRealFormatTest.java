package com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.out.soap;

import org.junit.jupiter.api.Test;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * A3 / SII-01. Respuesta de CrSeed.jws con el formato del manual oficial
 * "Autenticación automática" (sii.cl/servicios_online/docs/autenticacion.pdf, 5.2.3.1):
 * el XML SII:RESPUESTA llega ESCAPADO dentro de getSeedReturn. Datos sintéticos.
 * Rojo hoy: el cliente busca "<SEMILLA>" literal y no lo encuentra.
 */
class A3AuthSeedRealFormatTest {

    @SuppressWarnings("unchecked")
    private SiiAuthSoapClient clientReturning(String body) throws Exception {
        HttpClient http = mock(HttpClient.class);
        HttpResponse<String> resp = mock(HttpResponse.class);
        when(resp.statusCode()).thenReturn(200);
        when(resp.body()).thenReturn(body);
        when(http.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(resp);
        return new SiiAuthSoapClient("https://sii.invalid/DTEWS", http);
    }

    @Test
    void semillaEscapadaComoLaEntregaElSii() throws Exception {
        String body = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<soapenv:Envelope xmlns:soapenv=\"http://schemas.xmlsoap.org/soap/envelope/\">"
                + "<soapenv:Body><ns1:getSeedResponse xmlns:ns1=\"http://DefaultNamespace\">"
                + "<getSeedReturn xsi:type=\"xsd:string\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" xmlns:xsd=\"http://www.w3.org/2001/XMLSchema\">"
                + "&lt;?xml version=&quot;1.0&quot; encoding=&quot;UTF-8&quot;?&gt;"
                + "&lt;SII:RESPUESTA xmlns:SII=&quot;http://www.sii.cl/XMLSchema&quot;&gt;"
                + "&lt;SII:RESP_HDR&gt;&lt;ESTADO&gt;00&lt;/ESTADO&gt;&lt;/SII:RESP_HDR&gt;"
                + "&lt;SII:RESP_BODY&gt;&lt;SEMILLA&gt;000000000078&lt;/SEMILLA&gt;&lt;/SII:RESP_BODY&gt;"
                + "&lt;/SII:RESPUESTA&gt;"
                + "</getSeedReturn></ns1:getSeedResponse></soapenv:Body></soapenv:Envelope>";
        assertEquals("000000000078", clientReturning(body).getSeed());
    }

    @Test
    void tokenEscapadoComoLoEntregaElSii() throws Exception {
        String body = "<soapenv:Envelope xmlns:soapenv=\"http://schemas.xmlsoap.org/soap/envelope/\">"
                + "<soapenv:Body><ns1:getTokenResponse xmlns:ns1=\"http://DefaultNamespace\"><getTokenReturn>"
                + "&lt;SII:RESPUESTA xmlns:SII=&quot;http://www.sii.cl/XMLSchema&quot;&gt;"
                + "&lt;SII:RESP_HDR&gt;&lt;ESTADO&gt;00&lt;/ESTADO&gt;&lt;GLOSA&gt;Token Creado&lt;/GLOSA&gt;&lt;/SII:RESP_HDR&gt;"
                + "&lt;SII:RESP_BODY&gt;&lt;TOKEN&gt;TOKENSINTETICO01&lt;/TOKEN&gt;&lt;/SII:RESP_BODY&gt;"
                + "&lt;/SII:RESPUESTA&gt;"
                + "</getTokenReturn></ns1:getTokenResponse></soapenv:Body></soapenv:Envelope>";
        assertEquals("TOKENSINTETICO01", clientReturning(body).getToken("<getToken/>"));
    }
}
