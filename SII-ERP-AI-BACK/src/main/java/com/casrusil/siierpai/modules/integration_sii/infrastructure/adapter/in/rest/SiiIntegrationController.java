package com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.in.rest;

import com.casrusil.siierpai.modules.integration_sii.domain.model.RcvData;
import com.casrusil.siierpai.modules.integration_sii.domain.model.SiiCertificate;
import com.casrusil.siierpai.modules.integration_sii.domain.model.SiiToken;
import com.casrusil.siierpai.modules.integration_sii.domain.port.in.AuthenticateSiiUseCase;
import com.casrusil.siierpai.modules.integration_sii.domain.port.in.DownloadRcvUseCase;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto.Pkcs12Handler;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Controlador REST para operaciones directas con el SII.
 * 
 * <p>
 * Expone funcionalidades de integración como la descarga manual del RCV
 * (Registro de Compras y Ventas). Útil para pruebas y sincronización bajo
 * demanda.
 * 
 * <h2>Endpoints:</h2>
 * <ul>
 * <li>{@code POST /api/v1/sii/ops/fetch-rcv}: Descargar RCV desde el SII.</li>
 * </ul>
 * 
 * @see DownloadRcvUseCase
 * @since 1.0
 */
@RestController
@RequestMapping("/api/v1/sii/ops")
@PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT')")
public class SiiIntegrationController {

    private final AuthenticateSiiUseCase authenticateSiiUseCase;
    private final DownloadRcvUseCase downloadRcvUseCase;
    private final Pkcs12Handler pkcs12Handler;
    private final com.casrusil.siierpai.shared.domain.event.EventPublisher eventPublisher;
    private final com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository companyRepository;

    @Value("${sii.test.cert.path:}")
    private String certPath;

    @Value("${sii.test.cert.password:}")
    private String certPassword;

    @org.springframework.beans.factory.annotation.Autowired
    private com.casrusil.siierpai.modules.sso.application.service.CompanyVerificationGuard verificationGuard;

    public SiiIntegrationController(AuthenticateSiiUseCase authenticateSiiUseCase,
            DownloadRcvUseCase downloadRcvUseCase,
            Pkcs12Handler pkcs12Handler,
            com.casrusil.siierpai.shared.domain.event.EventPublisher eventPublisher,
            com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository companyRepository) {
        this.authenticateSiiUseCase = authenticateSiiUseCase;
        this.downloadRcvUseCase = downloadRcvUseCase;
        this.pkcs12Handler = pkcs12Handler;
        this.eventPublisher = eventPublisher;
        this.companyRepository = companyRepository;
    }

    @PostMapping("/fetch-rcv")
    public ResponseEntity<List<RcvData>> fetchRcv(@RequestParam(required = false) String rutEmpresa,
            @RequestParam String period,
            @RequestParam(defaultValue = "true") boolean isPurchase) {

        if (certPath.isEmpty() || certPassword.isEmpty()) {
            throw new IllegalStateException(
                    "SII Certificate not configured. Set sii.test.cert.path and sii.test.cert.password");
        }

        // La empresa sale del JWT y el RUT de su ficha. Antes el RUT venía del cliente
        // (se podía bajar el registro de otra empresa y guardarlo en la propia) y, sin
        // contexto, se usaba una empresa al azar.
        CompanyId companyId = CompanyContext.requireCompanyId();
        verificationGuard.requireVerified(companyId, "consultar el Registro de Compras y Ventas en el SII");
        String companyRut = companyRepository.findById(companyId)
                .orElseThrow(() -> new IllegalStateException("Empresa no encontrada"))
                .getRut();
        if (rutEmpresa != null && !rutEmpresa.isBlank()
                && !com.casrusil.siierpai.shared.domain.valueobject.Rut.sameRut(rutEmpresa, companyRut)) {
            throw new IllegalArgumentException("Solo se puede descargar el RCV del RUT de la empresa (" + companyRut + ").");
        }

        // 1. Load Certificate
        SiiCertificate certificate = pkcs12Handler.loadCertificate(certPath, certPassword);

        // 2. Authenticate
        SiiToken token = authenticateSiiUseCase.authenticate(certificate);

        // 3. Download RCV
        List<RcvData> rcvData;
        if (isPurchase) {
            rcvData = downloadRcvUseCase.downloadPurchaseRegister(token, companyId, companyRut, period);
        } else {
            rcvData = downloadRcvUseCase.downloadSalesRegister(token, companyId, companyRut, period);
        }

        // 4. Publish Event
        eventPublisher.publish(new com.casrusil.siierpai.modules.integration_sii.domain.event.RcvDownloadedEvent(
                companyId, rcvData));

        return ResponseEntity.ok(rcvData);
    }
}
