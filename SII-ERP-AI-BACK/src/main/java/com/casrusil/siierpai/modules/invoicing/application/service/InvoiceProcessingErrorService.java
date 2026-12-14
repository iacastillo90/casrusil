package com.casrusil.siierpai.modules.invoicing.application.service;

import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceProcessingError;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceProcessingErrorRepository;
import com.casrusil.siierpai.shared.domain.exception.DomainException;
import com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Registra y resuelve los errores de procesos automáticos de facturación (B06).
 *
 * <p>El mensaje guardado es apto para el usuario: los errores de validación del
 * documento se muestran tal cual; los internos (base de datos, NPE...) se reemplazan
 * por una referencia que también queda en el log, para no exponer detalles.</p>
 */
@Service
public class InvoiceProcessingErrorService {

    /** El documento del SII no pasó las validaciones (monto, tipo, RUT...). */
    public static final String RCV_DOCUMENT_INVALID = "RCV_DOCUMENT_INVALID";
    /** Error interno al guardar el documento; el detalle está en el log con la referencia. */
    public static final String RCV_DOCUMENT_INTERNAL_ERROR = "RCV_DOCUMENT_INTERNAL_ERROR";

    private static final Logger log = LoggerFactory.getLogger(InvoiceProcessingErrorService.class);
    private static final int MAX_MESSAGE = 1000;

    private final InvoiceProcessingErrorRepository repository;
    private final Clock clock;

    @Autowired
    public InvoiceProcessingErrorService(InvoiceProcessingErrorRepository repository) {
        this(repository, Clock.systemUTC());
    }

    InvoiceProcessingErrorService(InvoiceProcessingErrorRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /**
     * Guarda el error en una transacción propia: queda registrado aunque la operación
     * que falló se revierta.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public InvoiceProcessingError record(CompanyId companyId, String source, String reference, Exception cause) {
        String errorCode;
        String message;
        if (cause instanceof DomainException domain) {
            errorCode = domain.getErrorCode() != null ? domain.getErrorCode() : RCV_DOCUMENT_INVALID;
            message = domain.getMessage();
        } else if (cause instanceof IllegalArgumentException) {
            errorCode = RCV_DOCUMENT_INVALID;
            message = cause.getMessage();
        } else {
            String ref = UUID.randomUUID().toString().substring(0, 8);
            log.error("Error interno en {} para {} [ref={}]", source, reference, ref, cause);
            errorCode = RCV_DOCUMENT_INTERNAL_ERROR;
            message = "Error interno al registrar el documento (ref " + ref + ").";
        }
        if (message == null || message.isBlank()) {
            message = "El documento no se pudo registrar.";
        }
        if (message.length() > MAX_MESSAGE) {
            message = message.substring(0, MAX_MESSAGE);
        }
        return repository.save(InvoiceProcessingError.open(companyId, source, reference, errorCode, message,
                clock.instant()));
    }

    /** El documento se registró (o ya existía): sus errores anteriores dejan de estar abiertos. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int resolveByReference(CompanyId companyId, String source, String reference) {
        return repository.resolveOpenByReference(companyId, source, reference, clock.instant());
    }

    @Transactional(readOnly = true)
    public List<InvoiceProcessingError> open(CompanyId companyId) {
        return repository.findOpenByCompany(companyId);
    }

    /** Marca resuelto un error de la empresa; 404 si no es de ella o ya estaba resuelto. */
    @Transactional
    public void resolve(CompanyId companyId, UUID id) {
        Instant now = clock.instant();
        if (!repository.resolve(companyId, id, now)) {
            throw new ResourceNotFoundException("El error indicado no existe o ya estaba resuelto.");
        }
    }
}
