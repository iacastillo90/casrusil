package com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.in.rest;

import com.casrusil.siierpai.modules.integration_sii.domain.exception.SiiParsingException;
import com.casrusil.siierpai.modules.integration_sii.domain.model.Caf;
import com.casrusil.siierpai.modules.integration_sii.domain.port.out.CafRepository;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.parser.CafParser;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.domain.valueobject.Rut;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Controlador REST para la gestión de CAF (Código de Autorización de Folios).
 * 
 * <p>
 * Permite la carga de archivos XML de folios autorizados por el SII.
 * Estos archivos son necesarios para emitir facturas electrónicas válidas.
 * 
 * <h2>Endpoints:</h2>
 * <ul>
 * <li>{@code POST /api/v1/sii/caf}: Cargar archivo CAF XML.</li>
 * </ul>
 * 
 * @see CafParser
 * @since 1.0
 */
@RestController
@RequestMapping("/api/v1/sii/caf")
@PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT')")
public class CafController {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(CafController.class);

    private final CafParser cafParser;
    private final CafRepository cafRepository;
    private final CompanyRepository companyRepository;

    public CafController(CafParser cafParser, CafRepository cafRepository, CompanyRepository companyRepository) {
        this.cafParser = cafParser;
        this.cafRepository = cafRepository;
        this.companyRepository = companyRepository;
    }

    @PostMapping(consumes = "multipart/form-data")
    public ResponseEntity<String> uploadCaf(
            @RequestParam("file") MultipartFile file) {
        // La empresa sale del JWT (CompanyContext), nunca de un parámetro del cliente.
        CompanyId companyId = com.casrusil.siierpai.shared.infrastructure.context.CompanyContext.requireCompanyId();

        String xmlContent;
        try {
            xmlContent = new String(file.getBytes(), StandardCharsets.ISO_8859_1); // SII uses ISO-8859-1
        } catch (IOException e) {
            return ResponseEntity.badRequest().body("No se pudo leer el archivo.");
        }

        Caf caf;
        try {
            caf = cafParser.parse(xmlContent);
        } catch (SiiParsingException e) {
            log.warn("CAF rechazado para la empresa {}: {}", companyId, e.getMessage());
            return ResponseEntity.badRequest().body("El archivo no es un CAF válido del SII.");
        }

        // Un CAF solo sirve para la empresa a la que el SII le autorizó los folios.
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new IllegalStateException("Empresa no encontrada"));
        if (!Rut.sameRut(caf.rutEmisor(), company.getRut())) {
            return ResponseEntity.badRequest()
                    .body("El CAF pertenece a otro RUT (" + caf.rutEmisor() + ") y no a esta empresa.");
        }

        cafRepository.save(companyId, caf);
        return ResponseEntity
                .ok("CAF uploaded successfully. Range: " + caf.rangoDesde() + " - " + caf.rangoHasta());
    }
}
