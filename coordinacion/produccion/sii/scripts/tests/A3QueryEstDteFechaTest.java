package com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.out.soap;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.concurrent.Flow;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A3 / SII-05. QueryEstDte.jws exige FechaEmisionDte en formato DDMMAAAA (manual "Consulta de estado de DTE",
 * sii.cl/servicios_online/docs/estado_dte.pdf, tabla 3-2). Hoy se envía 2026-11-17. Rojo hoy.
 */
class A3QueryEstDteFechaTest {

    @Test
    @SuppressWarnings("unchecked")
    void fechaEmisionVaEnDdMmAaaa() throws Exception {
        HttpClient http = mock(HttpClient.class);
        HttpResponse<String> resp = mock(HttpResponse.class);
        when(resp.statusCode()).thenReturn(200);
        when(resp.body()).thenReturn("<x><getEstDteReturn>&lt;SII:RESPUESTA&gt;&lt;SII:RESP_HDR&gt;&lt;ESTADO&gt;DOK&lt;/ESTADO&gt;"
                + "&lt;/SII:RESP_HDR&gt;&lt;/SII:RESPUESTA&gt;</getEstDteReturn></x>");
        when(http.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(resp);

        SiiDteStatusSoapClient client = new SiiDteStatusSoapClient("https://sii.invalid/up", "https://sii.invalid/dte", http);
        try {
            client.queryDte("TOKEN", "11111111", "1", "76123456", "7", "76987654", "3", 33, 10L,
                    LocalDate.of(2026, 11, 17), new BigDecimal("1190"));
        } catch (RuntimeException ignored) {
            // El parseo de la respuesta sintética no es lo que se prueba aquí.
        }
        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http).send(captor.capture(), any(HttpResponse.BodyHandler.class));
        String body = bodyOf(captor.getValue());
        assertTrue(body.contains(">17112026</FechaEmisionDte>"), "FechaEmisionDte enviada: " + body
                .replaceAll("(?s).*<FechaEmisionDte[^>]*>([^<]*)</FechaEmisionDte>.*", "$1"));
    }

    private static String bodyOf(HttpRequest request) throws Exception {
        StringBuilder sb = new StringBuilder();
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        request.bodyPublisher().orElseThrow().subscribe(new Flow.Subscriber<ByteBuffer>() {
            public void onSubscribe(Flow.Subscription s) { s.request(Long.MAX_VALUE); }
            public void onNext(ByteBuffer b) { sb.append(StandardCharsets.UTF_8.decode(b)); }
            public void onError(Throwable t) { done.countDown(); }
            public void onComplete() { done.countDown(); }
        });
        done.await();
        return sb.toString();
    }
}
