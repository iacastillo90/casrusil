package com.casrusil.siierpai.modules.invoicing.application.service;

import com.casrusil.siierpai.modules.invoicing.domain.event.InvoiceCreatedEvent;
import com.casrusil.siierpai.modules.invoicing.domain.exception.FolioNotAvailableException;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.FolioSource;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class InvoiceManagementServiceTest {

    private StubInvoiceRepository invoiceRepository;
    private StubEventPublisher eventPublisher;
    private StubFolioSource folioSource;
    private InvoiceManagementService service;

    @BeforeEach
    void setUp() {
        invoiceRepository = new StubInvoiceRepository();
        eventPublisher = new StubEventPublisher();
        folioSource = new StubFolioSource();
        service = new InvoiceManagementService(
                invoiceRepository,
                eventPublisher,
                mock(InvoiceAuditTrailService.class),
                mock(AccountingEntryRepository.class),
                folioSource,
                idempotencyStore,
                mock(org.springframework.transaction.PlatformTransactionManager.class));
    }

    private final StubIdempotencyStore idempotencyStore = new StubIdempotencyStore();

    @Test
    void createInvoice_sameIdempotencyKeyAndContent_returnsSameInvoiceWithoutSecondFolio() {
        CompanyId company = CompanyId.random();
        com.casrusil.siierpai.modules.invoicing.application.idempotency.IdempotencyKeyHolder.set("clave-doble-clic-1");
        try {
            Invoice first = create(company, emission(company));
            invoiceRepository.byId = first;
            Invoice second = create(company, emission(company));

            assertEquals(first.getId(), second.getId());
            assertEquals(first.getFolio(), second.getFolio());
            assertEquals(1, folioSource.calls, "El segundo envío no debe reservar otro folio");
        } finally {
            com.casrusil.siierpai.modules.invoicing.application.idempotency.IdempotencyKeyHolder.clear();
        }
    }

    @Test
    void createInvoice_sameIdempotencyKeyDifferentContent_is422AndConsumesNoFolio() {
        CompanyId company = CompanyId.random();
        com.casrusil.siierpai.modules.invoicing.application.idempotency.IdempotencyKeyHolder.set("clave-reusada-2");
        try {
            Invoice first = create(company, emission(company));
            invoiceRepository.byId = first;
            Invoice other = Invoice.create(company, InvoiceType.FACTURA_ELECTRONICA, null, "76123456-7",
                    "12345678-5", LocalDate.of(2026, 11, 30), new BigDecimal("2000"), new BigDecimal("380"),
                    new BigDecimal("2380"), Collections.emptyList());

            assertThrows(com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException.class,
                    () -> create(company, other));
            assertEquals(1, folioSource.calls);
        } finally {
            com.casrusil.siierpai.modules.invoicing.application.idempotency.IdempotencyKeyHolder.clear();
        }
    }

    @Test
    void createInvoice_withoutIdempotencyKey_keepsPreviousBehaviour() {
        CompanyId company = CompanyId.random();
        CompanyContext.runInCompanyContext(company, () -> service.createInvoice(emission(company)));
        CompanyContext.runInCompanyContext(company, () -> service.createInvoice(emission(company)));
        assertEquals(2, folioSource.calls);
        assertTrue(idempotencyStore.entries.isEmpty());
    }

    private Invoice create(CompanyId company, Invoice invoice) {
        Invoice[] result = new Invoice[1];
        CompanyContext.runInCompanyContext(company, () -> result[0] = service.createInvoice(invoice));
        return result[0];
    }

    private Invoice emission(CompanyId company) {
        return Invoice.create(company, InvoiceType.FACTURA_ELECTRONICA, null, "76123456-7", "12345678-5",
                LocalDate.of(2026, 11, 30), new BigDecimal("1000"), new BigDecimal("190"), new BigDecimal("1190"),
                Collections.emptyList());
    }

    static class StubIdempotencyStore implements com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceIdempotencyStore {
        final java.util.Map<String, Entry> entries = new java.util.HashMap<>();
        final java.util.Map<UUID, String> reservations = new java.util.HashMap<>();

        @Override
        public Optional<Entry> find(CompanyId companyId, String key) {
            return Optional.ofNullable(entries.get(companyId.value() + key));
        }

        @Override
        public UUID reserve(CompanyId companyId, String key, String requestHash, int tipoDte) {
            String k = companyId.value() + key;
            if (entries.containsKey(k)) {
                throw new KeyAlreadyReservedException(key, null);
            }
            entries.put(k, new Entry(requestHash, null));
            UUID id = UUID.randomUUID();
            reservations.put(id, k);
            return id;
        }

        @Override
        public void complete(UUID reservationId, UUID invoiceId, Long folio) {
            String k = reservations.get(reservationId);
            entries.put(k, new Entry(entries.get(k).requestHash(), invoiceId));
        }
    }

    @Test
    void createInvoice_shouldPublishEvent() {
        // Given
        CompanyId companies = CompanyId.random();
        Invoice invoice = Invoice.create(
                companies,
                InvoiceType.FACTURA_ELECTRONICA,
                123L,
                "76.123.456-7",
                "12.345.678-9",
                LocalDate.now(),
                new BigDecimal("1000"),
                new BigDecimal("190"),
                new BigDecimal("1190"),
                Collections.emptyList());

        // When
        CompanyContext.runInCompanyContext(companies, () -> {
            service.createInvoice(invoice);
        });

        // Then
        assertTrue(invoiceRepository.saved);
        assertEquals(1, eventPublisher.events.size());
        assertTrue(eventPublisher.events.get(0) instanceof InvoiceCreatedEvent);
        assertEquals(invoice, ((InvoiceCreatedEvent) eventPublisher.events.get(0)).invoice());
    }

    @Test
    void createInvoice_shouldAssignFolioFromServerSideSourceWhenNull() {
        // Given
        CompanyId companies = CompanyId.random();
        folioSource.next = Optional.of(500L);
        Invoice invoice = Invoice.create(
                companies,
                InvoiceType.FACTURA_ELECTRONICA,
                null,
                "76.123.456-7",
                "12.345.678-9",
                LocalDate.now(),
                new BigDecimal("1000"),
                new BigDecimal("190"),
                new BigDecimal("1190"),
                Collections.emptyList());

        // When
        CompanyContext.runInCompanyContext(companies, () -> service.createInvoice(invoice));

        // Then
        assertTrue(invoiceRepository.saved);
        assertEquals(500L, invoiceRepository.lastSaved.getFolio());
        assertEquals(1, folioSource.calls);
    }

    @Test
    void createInvoice_shouldThrowWhenNoFolioAvailable() {
        // Given
        CompanyId companies = CompanyId.random();
        folioSource.next = Optional.empty();
        Invoice invoice = Invoice.create(
                companies,
                InvoiceType.FACTURA_ELECTRONICA,
                null,
                "76.123.456-7",
                "12.345.678-9",
                LocalDate.now(),
                new BigDecimal("1000"),
                new BigDecimal("190"),
                new BigDecimal("1190"),
                Collections.emptyList());

        // When / Then
        assertThrows(FolioNotAvailableException.class,
                () -> CompanyContext.runInCompanyContext(companies, () -> service.createInvoice(invoice)));
        assertEquals(false, invoiceRepository.saved);
    }

    static class StubFolioSource implements FolioSource {
        Optional<Long> next = Optional.of(1L);
        int calls = 0;

        @Override
        public Optional<Long> reserveNextFolio(CompanyId companyId, int tipoDte) {
            calls++;
            return next;
        }
    }

    static class StubInvoiceRepository implements InvoiceRepository {
        boolean saved = false;
        Invoice lastSaved;

        @Override
        public Invoice save(Invoice invoice) {
            saved = true;
            lastSaved = invoice;
            return invoice;
        }

        Invoice byId;

        @Override
        public Optional<Invoice> findById(UUID id) {
            return byId != null && byId.getId().equals(id) ? Optional.of(byId) : Optional.empty();
        }

        @Override
        public List<Invoice> findByCompanyId(CompanyId companies) {
            return Collections.emptyList();
        }

        @Override
        public boolean existsByCompanyIdAndTypeCodeAndFolioAndIssuerRut(CompanyId companies, Integer typeCode, Long folio, String issuerRut) {
            return false;
        }

        @Override
        public boolean existsByCompanyIdAndOrigin(CompanyId companies, String origin) {
            return false;
        }

        @Override
        public Optional<Invoice> findByCompanyIdAndTypeCodeAndFolio(CompanyId companies, Integer typeCode, Long folio) {
            return Optional.empty();
        }

        @Override
        public Optional<Invoice> findFirstByCompanyIdAndTypeCodeAndFolio(CompanyId companies, Integer typeCode,
                Long folio) {
            return Optional.empty();
        }

        @Override
        public java.util.List<Invoice> findByDteStatus(String dteStatus) {
            return java.util.Collections.emptyList();
        }

        @Override
        public Optional<Long> findMaxFolioInRange(CompanyId companies, int typeCode, long fromFolio, long toFolio) {
            return Optional.empty();
        }

        @Override
        public void deleteInPeriod(CompanyId companies, LocalDate start, LocalDate end) {
            // No-op for test stub
        }

        @Override
        public List<Invoice> findByCompanyIdAndDateBetween(CompanyId companies, LocalDate start, LocalDate end) {
            return Collections.emptyList();
        }

        @Override
        public List<Invoice> findRecentByCompanyId(CompanyId companies, int limit) {
            return Collections.emptyList();
        }
    }

    static class StubEventPublisher implements ApplicationEventPublisher {
        List<Object> events = new ArrayList<>();

        @Override
        public void publishEvent(Object event) {
            events.add(event);
        }
    }
}
