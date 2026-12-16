package com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.in.rest;

import com.casrusil.siierpai.modules.integration_sii.domain.model.RcvData;
import com.casrusil.siierpai.modules.integration_sii.domain.model.SiiToken;
import com.casrusil.siierpai.modules.integration_sii.domain.port.in.AuthenticateSiiUseCase;
import com.casrusil.siierpai.modules.integration_sii.domain.port.in.DownloadRcvUseCase;
import com.casrusil.siierpai.modules.integration_sii.domain.port.out.CafRepository;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto.CompanySiiCertificateProvider;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.SearchInvoicesUseCase;
import com.casrusil.siierpai.modules.sso.application.service.CompanyVerificationGuard;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Estado de la conexión de la empresa con el SII, para la pantalla "SII".
 *
 * <p>
 * Todo sale de datos reales de la empresa: si subió su certificado y si está vigente, cuántos
 * folios le quedan por tipo de documento y la fecha del último documento que llegó desde el SII.
 *
 * <p>
 * {@code POST /sync} descarga el RCV del mes en curso (compras y ventas) con el certificado de la
 * empresa. Sin certificado, o con la empresa sin verificar, responde 409 sin llamar al SII. Ojo:
 * el cliente RCV del SII no se ha probado contra el SII real; mientras tanto, el camino probado es
 * importar el CSV que se descarga desde el sitio del SII.
 */
@RestController
@RequestMapping("/api/v1/sii")
@PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT')")
public class SiiStatusController {

    /** Con menos folios que esto, el tipo de documento se muestra como pendiente de pedir CAF. */
    static final long LOW_FOLIOS = 10;

    private final CompanySiiCertificateProvider certificateProvider;
    private final CafRepository cafRepository;
    private final SearchInvoicesUseCase searchInvoicesUseCase;
    private final AuthenticateSiiUseCase authenticateSiiUseCase;
    private final DownloadRcvUseCase downloadRcvUseCase;
    private final CompanyRepository companyRepository;
    private final CompanyVerificationGuard verificationGuard;

    public SiiStatusController(CompanySiiCertificateProvider certificateProvider, CafRepository cafRepository,
            SearchInvoicesUseCase searchInvoicesUseCase, AuthenticateSiiUseCase authenticateSiiUseCase,
            DownloadRcvUseCase downloadRcvUseCase, CompanyRepository companyRepository,
            CompanyVerificationGuard verificationGuard) {
        this.certificateProvider = certificateProvider;
        this.cafRepository = cafRepository;
        this.searchInvoicesUseCase = searchInvoicesUseCase;
        this.authenticateSiiUseCase = authenticateSiiUseCase;
        this.downloadRcvUseCase = downloadRcvUseCase;
        this.companyRepository = companyRepository;
        this.verificationGuard = verificationGuard;
    }

    @GetMapping("/status")
    public ResponseEntity<SiiStatus> status() {
        CompanyId companyId = CompanyContext.requireCompanyId();
        Map<String, String> details = new LinkedHashMap<>();

        CompanySiiCertificateProvider.Status cert = certificateProvider.status(companyId);
        String certState;
        if (cert.uploaded() && cert.expired()) {
            certState = "ERROR";
            details.put("sii", "El certificado digital venció el " + cert.validUntil() + ".");
        } else if (cert.usable()) {
            certState = "SYNCED";
        } else {
            certState = "PENDING";
            details.put("sii", "Falta subir el certificado digital de la empresa.");
        }

        Map<String, Long> folios = cafRepository.remainingFoliosByType(companyId);
        String cafState;
        if (folios.isEmpty()) {
            cafState = "PENDING";
            details.put("caf", "No hay CAF cargados: no se pueden emitir documentos.");
        } else if (folios.values().stream().anyMatch(left -> left < LOW_FOLIOS)) {
            cafState = "PENDING";
            details.put("caf", "Quedan pocos folios en algún tipo de documento; pide un CAF nuevo en el SII.");
        } else {
            cafState = "SYNCED";
        }

        Optional<LocalDate> lastFromSii = searchInvoicesUseCase.getInvoicesByCompany(companyId).stream()
                .filter(i -> Invoice.ORIGIN_SII.equals(i.getOrigin()) && i.getDate() != null)
                .map(Invoice::getDate)
                .max(LocalDate::compareTo);
        String dteState = lastFromSii.isPresent() ? "SYNCED" : "PENDING";
        if (lastFromSii.isEmpty()) {
            details.put("dte", "Todavía no llega ningún documento desde el SII.");
        }

        return ResponseEntity.ok(new SiiStatus(
                lastFromSii.map(d -> d.atStartOfDay().toString()).orElse(null),
                null,
                new Modules(certState, cafState, dteState),
                folios,
                cert.validUntil() != null ? cert.validUntil().toString() : null,
                details,
                details.isEmpty() ? null : String.join(" ", details.values())));
    }

    @PostMapping("/sync")
    public ResponseEntity<SyncResult> sync() {
        CompanyId companyId = CompanyContext.requireCompanyId();
        verificationGuard.requireVerified(companyId, "sincronizar con el SII");
        CompanySiiCertificateProvider.Status cert = certificateProvider.status(companyId);
        if (!cert.usable()) {
            throw new IllegalStateException(cert.uploaded() && cert.expired()
                    ? "El certificado digital de la empresa venció. Sube uno vigente para sincronizar con el SII."
                    : "La empresa no tiene certificado digital del SII. Súbelo en Configuración para sincronizar.");
        }
        String companyRut = companyRepository.findById(companyId)
                .orElseThrow(() -> new IllegalStateException("Empresa no encontrada"))
                .getRut();
        String period = YearMonth.now(ZoneId.of("America/Santiago")).toString();

        SiiToken token = authenticateSiiUseCase.authenticate(certificateProvider.load(companyId));
        // Cada descarga publica DtesDownloadedEvent; el listener de facturación guarda compras y
        // ventas por separado y descarta los duplicados.
        List<RcvData> purchases = downloadRcvUseCase.downloadPurchaseRegister(token, companyId, companyRut, period);
        List<RcvData> sales = downloadRcvUseCase.downloadSalesRegister(token, companyId, companyRut, period);

        return ResponseEntity.ok(new SyncResult(true, period, purchases.size(), sales.size(),
                "Período " + period + ": " + purchases.size() + " compras y " + sales.size()
                        + " ventas leídas desde el SII."));
    }

    /**
     * @param lastSync  fecha del último documento que llegó desde el SII (null si ninguno)
     * @param nextSync  no hay descarga programada: siempre null
     * @param folios    folios disponibles por tipo de documento
     * @param details   qué falta en cada módulo (sii, caf, dte), en palabras simples
     * @param lastError todo lo que falta, en una línea
     */
    public record SiiStatus(String lastSync, String nextSync, Modules modules, Map<String, Long> folios,
            String certificateValidUntil, Map<String, String> details, String lastError) {
    }

    public record SyncResult(boolean success, String period, int purchases, int sales, String message) {
    }

    public record Modules(String sii, String caf, String dte) {
    }
}
