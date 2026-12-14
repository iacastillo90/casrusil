package com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.out.rest;

import com.casrusil.siierpai.modules.integration_sii.domain.exception.SiiUploadRejectedException;
import com.casrusil.siierpai.shared.domain.exception.ErrorCodes;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpClient.Version;
import java.nio.charset.StandardCharsets;

@Component
public class SiiUploadClient {

    private final HttpClient httpClient;

    @Value("${sii.url.upload:https://maullin.sii.cl/cgi_dte/UPL/DTEUpload}")
    private String uploadUrl;

    public SiiUploadClient() {
        this.httpClient = HttpClient.newBuilder().version(Version.HTTP_1_1).build();
    }

    public String uploadEnvioDte(String token, String envioDteXml, String rutEmisor, String rutEmpresa) {
        // El SII requiere un formato Multipart específico con headers precisos
        String boundary = "---boundary" + System.currentTimeMillis();

        // Construir el cuerpo Multipart a mano
        String body = buildMultipartBody(boundary, envioDteXml, rutEmisor, rutEmpresa);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(uploadUrl))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .header("User-Agent", "Mozilla/4.0 (compatible; PROG 1.0; Windows NT 5.0; YComp 5.0.2.4)")
                .header("Cookie", "TOKEN=" + token) // Autenticación vía Cookie
                // El sobre declara encoding ISO-8859-1 y la firma se calculó sobre esos
                // bytes: enviarlo en UTF-8 rompe la firma si hay tildes o eñes.
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1)))
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                throw new RuntimeException("SII Upload failed with status: " + response.statusCode());
            }

            // Parsear respuesta para obtener el Track ID
            return extractTrackId(response.body());

        } catch (SiiUploadRejectedException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("Error subiendo DTE al SII", e);
        }
    }

    private String buildMultipartBody(String boundary, String xmlContent, String rutEmisor, String rutEmpresa) {
        String filename = "envio_" + System.currentTimeMillis() + ".xml";
        StringBuilder sb = new StringBuilder();

        // Part 1: rutSender
        sb.append("--").append(boundary).append("\r\n");
        sb.append("Content-Disposition: form-data; name=\"rutSender\"\r\n\r\n");
        sb.append(rutEmisor.split("-")[0]).append("\r\n");

        // Part 2: dvSender
        sb.append("--").append(boundary).append("\r\n");
        sb.append("Content-Disposition: form-data; name=\"dvSender\"\r\n\r\n");
        sb.append(rutEmisor.split("-")[1]).append("\r\n");

        // Part 3: rutCompany
        sb.append("--").append(boundary).append("\r\n");
        sb.append("Content-Disposition: form-data; name=\"rutCompany\"\r\n\r\n");
        sb.append(rutEmpresa.split("-")[0]).append("\r\n");

        // Part 4: dvCompany
        sb.append("--").append(boundary).append("\r\n");
        sb.append("Content-Disposition: form-data; name=\"dvCompany\"\r\n\r\n");
        sb.append(rutEmpresa.split("-")[1]).append("\r\n");

        // Part 5: archivo
        sb.append("--").append(boundary).append("\r\n");
        sb.append("Content-Disposition: form-data; name=\"archivo\"; filename=\"").append(filename).append("\"\r\n");
        sb.append("Content-Type: text/xml\r\n\r\n");
        sb.append(xmlContent).append("\r\n");

        // End boundary
        sb.append("--").append(boundary).append("--\r\n");

        return sb.toString();
    }

    /**
     * Lee la respuesta {@code RECEPCIONDTE}. Códigos de STATUS según el manual del SII
     * "Envío de DTE (upload)", sección 2.1 (https://www.sii.cl/factura_electronica/envio.pdf):
     * 0 Upload OK; 1 el Sender no tiene permiso para enviar; 2 error en tamaño del
     * archivo; 3 archivo cortado; 5 no está autenticado; 6 empresa no autorizada a
     * enviar archivos; 7 esquema inválido; 8 firma del documento; 9 sistema bloqueado;
     * otro: error interno.
     */
    static String extractTrackId(String responseBody) {
        String body = responseBody == null ? "" : responseBody;
        String status = tag(body, "STATUS");
        if (status != null && !"0".equals(status)) {
            throw rejection(status);
        }
        String trackId = tag(body, "TRACKID");
        if (trackId == null || trackId.isBlank()) {
            throw new SiiUploadRejectedException(ErrorCodes.SII_UPLOAD_REJECTED, status,
                    "El SII no devolvió un número de seguimiento (Track ID) para el envío.");
        }
        return trackId;
    }

    public static SiiUploadRejectedException rejection(String status) {
        return switch (status) {
            case "1" -> new SiiUploadRejectedException(ErrorCodes.SII_SENDER_NOT_AUTHORIZED, status,
                    "El SII rechazó el envío: el firmante del certificado no está autorizado para enviar "
                            + "documentos de esta empresa. El representante legal debe autorizar a esa persona "
                            + "como usuario autorizado de facturación electrónica en sii.cl, o se debe usar el certificado de un usuario ya autorizado.");
            case "6" -> new SiiUploadRejectedException(ErrorCodes.SII_COMPANY_NOT_AUTHORIZED, status,
                    "El SII rechazó el envío: la empresa no está autorizada para enviar documentos "
                            + "electrónicos en este ambiente.");
            case "5" -> new SiiUploadRejectedException(ErrorCodes.SII_UPLOAD_REJECTED, status,
                    "El SII rechazó el envío porque la sesión no está autenticada. Se renovará el token; "
                            + "vuelve a intentarlo.");
            case "2" -> uploadRejected(status, "el tamaño del archivo no es válido");
            case "3" -> uploadRejected(status, "el archivo llegó cortado");
            case "7" -> uploadRejected(status, "el XML no cumple el esquema");
            case "8" -> uploadRejected(status, "la firma del documento no es válida");
            case "9" -> uploadRejected(status, "el sistema del SII está bloqueado; intenta más tarde");
            default -> uploadRejected(status, "error interno del SII");
        };
    }

    private static SiiUploadRejectedException uploadRejected(String status, String reason) {
        return new SiiUploadRejectedException(ErrorCodes.SII_UPLOAD_REJECTED, status,
                "El SII rechazó el envío (STATUS " + status + "): " + reason + ".");
    }

    private static String tag(String body, String name) {
        int start = body.indexOf("<" + name + ">");
        int end = body.indexOf("</" + name + ">");
        if (start == -1 || end == -1 || end < start) {
            return null;
        }
        return body.substring(start + name.length() + 2, end).trim();
    }
}
